#include <android/log.h>
#include <jni.h>
#include <string>
#include <vector>
#include <algorithm>
#include <unistd.h>
#include <sampling.h>

#include "chat.h"
#include "common.h"
#include "llama.h"

#define TAG "wabot"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

static llama_model *g_model = nullptr;
static llama_context *g_ctx = nullptr;
static common_chat_templates_ptr g_tmpl;
static std::vector<llama_token> g_cached; // tokens currently held in the KV cache (prompt part)

constexpr int CTX_SIZE = 2048;
constexpr int BATCH_SIZE = 512;
constexpr int MAX_PROMPT_TOKENS = 1500;

static std::string bytes_to_string(JNIEnv *env, jbyteArray arr) {
    if (!arr) return "";
    jsize n = env->GetArrayLength(arr);
    std::string s((size_t) n, '\0');
    if (n > 0) env->GetByteArrayRegion(arr, 0, n, reinterpret_cast<jbyte *>(&s[0]));
    return s;
}

static jbyteArray string_to_bytes(JNIEnv *env, const std::string &s) {
    jbyteArray arr = env->NewByteArray((jsize) s.size());
    if (!s.empty()) env->SetByteArrayRegion(arr, 0, (jsize) s.size(), reinterpret_cast<const jbyte *>(s.data()));
    return arr;
}

static bool is_valid_utf8(const std::string &str) {
    const auto *b = reinterpret_cast<const unsigned char *>(str.c_str());
    int num;
    while (*b != 0x00) {
        if ((*b & 0x80) == 0x00) num = 1;
        else if ((*b & 0xE0) == 0xC0) num = 2;
        else if ((*b & 0xF0) == 0xE0) num = 3;
        else if ((*b & 0xF8) == 0xF0) num = 4;
        else return false;
        b += 1;
        for (int i = 1; i < num; ++i) {
            if ((*b & 0xC0) != 0x80) return false;
            b += 1;
        }
    }
    return true;
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_fayo_wabot_Llm_load(JNIEnv *env, jclass, jstring jlibdir, jstring jpath) {
    if (g_ctx) return JNI_TRUE;

    const char *libdir = env->GetStringUTFChars(jlibdir, nullptr);
    LOGI("loading backends from %s", libdir);
    ggml_backend_load_all_from_path(libdir);
    env->ReleaseStringUTFChars(jlibdir, libdir);
    llama_backend_init();

    const char *path = env->GetStringUTFChars(jpath, nullptr);
    LOGI("loading model %s", path);
    llama_model_params mp = llama_model_default_params();
    g_model = llama_model_load_from_file(path, mp);
    env->ReleaseStringUTFChars(jpath, path);
    if (!g_model) {
        LOGE("model load failed");
        return JNI_FALSE;
    }

    const int nt = std::max(2, std::min(4, (int) sysconf(_SC_NPROCESSORS_ONLN) - 2));
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = CTX_SIZE;
    cp.n_batch = BATCH_SIZE;
    cp.n_ubatch = BATCH_SIZE;
    cp.n_threads = nt;
    cp.n_threads_batch = nt;
    g_ctx = llama_init_from_model(g_model, cp);
    if (!g_ctx) {
        LOGE("context init failed");
        return JNI_FALSE;
    }
    g_tmpl = common_chat_templates_init(g_model, "");
    LOGI("model ready, %d threads", nt);
    return JNI_TRUE;
}

extern "C"
JNIEXPORT jbyteArray JNICALL
Java_com_fayo_wabot_Llm_generate(JNIEnv *env, jclass, jbyteArray jsys, jbyteArray juser, jint maxTokens) {
    if (!g_ctx || !g_model) return nullptr;

    const std::string sys = bytes_to_string(env, jsys);
    const std::string user = bytes_to_string(env, juser);

    // build the chat prompt: system message, then user message + assistant prefix
    std::vector<common_chat_msg> msgs;
    common_chat_msg m1;
    m1.role = "system";
    m1.content = sys;
    std::string prompt = common_chat_format_single(g_tmpl.get(), msgs, m1, false, false);
    msgs.push_back(m1);
    common_chat_msg m2;
    m2.role = "user";
    m2.content = user;
    prompt += common_chat_format_single(g_tmpl.get(), msgs, m2, true, false);

    std::vector<llama_token> toks = common_tokenize(g_ctx, prompt, true, true);
    if (toks.empty() || (int) toks.size() > MAX_PROMPT_TOKENS) {
        LOGE("bad prompt size %d", (int) toks.size());
        return nullptr;
    }

    // reuse the part of the prompt (the long system message) that is already in the KV cache
    int common = 0;
    while (common < (int) g_cached.size() && common < (int) toks.size() && g_cached[common] == toks[common]) common++;
    if (common >= (int) toks.size()) common = (int) toks.size() - 1;
    llama_memory_t mem = llama_get_memory(g_ctx);
    if (common <= 0 || !llama_memory_seq_rm(mem, 0, common, -1)) {
        llama_memory_clear(mem, false);
        common = 0;
    }
    g_cached.clear();
    LOGI("prompt %d tokens, %d reused from cache", (int) toks.size(), common);

    common_batch batch(g_ctx);
    for (int i = common; i < (int) toks.size(); i += BATCH_SIZE) {
        const int n = std::min((int) toks.size() - i, BATCH_SIZE);
        batch.clear();
        for (int j = 0; j < n; j++) {
            const bool want_logit = (i + j == (int) toks.size() - 1);
            batch.add(toks[i + j], i + j, 0, want_logit);
        }
        if (llama_process(g_ctx, LLAMA_PROCESS_TYPE_DECODE, batch.get()) != 0) {
            LOGE("prompt decode failed");
            llama_memory_clear(mem, false);
            return nullptr;
        }
    }
    g_cached = toks;

    common_params_sampling sparams;
    sparams.temp = 0.7f;
    common_sampler *smpl = common_sampler_init(g_model, sparams);

    int pos = (int) toks.size();
    std::string out;
    std::string cache;
    for (int i = 0; i < maxTokens && pos < CTX_SIZE - 8; i++) {
        const llama_token id = common_sampler_sample(smpl, g_ctx, -1);
        common_sampler_accept(smpl, id, true);
        if (llama_vocab_is_eog(llama_model_get_vocab(g_model), id)) break;

        cache += common_token_to_piece(g_ctx, id);
        if (is_valid_utf8(cache)) {
            out += cache;
            cache.clear();
        }

        batch.clear();
        batch.add(id, pos, 0, true);
        if (llama_process(g_ctx, LLAMA_PROCESS_TYPE_DECODE, batch.get()) != 0) {
            LOGE("token decode failed");
            break;
        }
        pos++;
    }
    common_sampler_free(smpl);
    return string_to_bytes(env, out);
}
