package com.fayo.wabot;

public class Llm {
    static {
        System.loadLibrary("wabot");
    }

    public static native boolean load(String nativeLibDir, String modelPath);

    public static native byte[] generate(byte[] system, byte[] user, int maxTokens);
}
