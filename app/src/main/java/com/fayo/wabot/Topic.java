package com.fayo.wabot;

import java.util.regex.Pattern;

// Works out what kind of message someone sent, so the reply fits it.
public enum Topic {
    WHO, PERSONAL, AFFECTION, PLAN, REQUEST, GOODNIGHT, THANKS, GREETING, ACK, OTHER;

    private static Pattern p(String re) {
        return Pattern.compile(re, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    private static final Pattern ACK_P = p("^\\s*(ok|okay|k|kk|okk+|alright|aight|cool|fine|noted|got it|no problem|np|yes|yeah|yep|nice|lol|haha+|hmm+|oh)[\\s.!]*$");
    private static final Pattern WHO_P = p("\\bwho are you\\b|\\bare you (a |an )?(bot|ai|robot|real|human|person)\\b|\\bwhat do you do\\b|\\bwhat are you\\b|\\bwhat can you do\\b");
    private static final Pattern PERSONAL_P = p("\\b(birthday|how old|your age|address|where do you live|where are you from|phone number|whatsapp number|your number|password|salary|relationship|are you single|married|parents|family|religion|surname|last name)\\b");
    private static final Pattern AFFECTION_P = p("\\b(i love you|love you|love u|miss you|miss u|like you|like u|crush|babe|baby|darling|sweetheart|honey|boyfriend|girlfriend|date me|kiss|handsome|beautiful)\\b|\u2764|\uD83D\uDE18|\uD83D\uDE0D|\uD83E\uDD70|\uD83D\uDC8B");
    private static final Pattern PLAN_P = p("\\b(free|available|busy|meet|meeting|come over|hang out|link up|tonight|tomorrow|today|weekend|schedule|plans?|when are you|when will you|where are you|what time)\\b");
    private static final Pattern REQUEST_P = p("\\b(send|share|forward|give me|i need|need you|please|pls|plz|can you|could you|help|notes|inform|tell him|tell fayo|let him know|remind|call me|reply)\\b");
    private static final Pattern GOODNIGHT_P = p("\\b(gn|good ?night|night night|sleep well|sweet dreams|nite)\\b");
    private static final Pattern THANKS_P = p("\\b(thanks|thank you|thank u|thx|appreciate it|appreciated)\\b");
    private static final Pattern GREETING_P = p("\\b(hi|hello|hey|heyy+|yo|gm|ga|ge|good (morning|afternoon|evening)|morning|afternoon|evening|how are you|how r u|how are you doing|how far|how you dey|wassup|wazzup|what'?s up|sup|how'?s it going)\\b|\uD83D\uDC4B");

    public static Topic classify(String msg) {
        if (ACK_P.matcher(msg).find()) return ACK;
        if (WHO_P.matcher(msg).find()) return WHO;
        if (PERSONAL_P.matcher(msg).find()) return PERSONAL;
        if (AFFECTION_P.matcher(msg).find()) return AFFECTION;
        if (PLAN_P.matcher(msg).find()) return PLAN;
        if (REQUEST_P.matcher(msg).find()) return REQUEST;
        if (GOODNIGHT_P.matcher(msg).find()) return GOODNIGHT;
        if (THANKS_P.matcher(msg).find()) return THANKS;
        if (GREETING_P.matcher(msg).find()) return GREETING;
        return OTHER;
    }

    // true = answered from varied ready-made lines, no AI needed
    public boolean isQuick() {
        return this == GOODNIGHT || this == THANKS || this == ACK;
    }

    // the instruction line given to the AI
    public String hint(boolean intro) {
        switch (this) {
            case GREETING:
                return intro ? "Greet them back and say Fayo is away and will reply when he is back."
                        : "Greet them back warmly in a fresh way and offer to take a message for Fayo.";
            case PERSONAL:
                return "They asked something personal about Fayo. Politely say you can't share that and offer to pass the question on to Fayo.";
            case AFFECTION:
                return "They are being affectionate. Respond kindly and briefly without flirting, and say you will pass their message on to Fayo.";
            case PLAN:
                return "They asked about Fayo's plans or availability. Say you can't speak for Fayo and will ask him to get back to them.";
            case REQUEST:
                return "They want something from Fayo, or are telling him something. Say you will pass it on to him, and describe it accurately.";
            case WHO:
                return "They ask what you are. Say honestly that you are an automated assistant that handles Fayo's messages while he is away.";
            default:
                return "Respond naturally and briefly to what they said. If it is meant for Fayo, say you will pass it on and describe it accurately.";
        }
    }

    // varied, safe lines used for quick replies and as the fallback when the AI's answer is rejected
    public String[] pool(boolean intro) {
        switch (this) {
            case GREETING:
                return intro
                        ? new String[]{"Fayo is away right now and will reply when he's back.",
                        "He's away at the moment, but he'll get back to you when he can.",
                        "Fayo can't chat right now, but he'll reply as soon as he's back."}
                        : new String[]{"Hey again! \uD83D\uDE0A Want me to pass anything on to Fayo?",
                        "Hi! Fayo's still away, but I can take a message for him.",
                        "Hello! Anything you'd like me to tell Fayo?"};
            case GOODNIGHT:
                return new String[]{"Good night! \uD83C\uDF19 I'll let Fayo know you said so.",
                        "Sleep well! I'll tell Fayo you stopped by.",
                        "Night night! I'll pass your message on to Fayo."};
            case THANKS:
                return new String[]{"You're welcome! \uD83D\uDE0A", "Anytime!", "No problem at all.", "Happy to help!"};
            case ACK:
                return new String[]{"Alright \uD83D\uDC4D", "Got it.", "Okay, noted.", "\uD83D\uDC4D"};
            case AFFECTION:
                return new String[]{"Aww, that's sweet! \uD83D\uDE0A I'll let Fayo know you said that.",
                        "That's kind of you! I'll pass your message on to Fayo.",
                        "I'll make sure Fayo sees your message \uD83D\uDE0A"};
            case PERSONAL:
                return new String[]{"That's something only Fayo can answer, so I'll pass your question on.",
                        "I can't share personal details, but I'll let Fayo know you asked.",
                        "I'm not able to share that, but I'll ask Fayo to get back to you."};
            case PLAN:
                return new String[]{"I can't speak for Fayo's plans, but I'll ask him to get back to you.",
                        "I don't know Fayo's schedule, but I'll let him know you asked.",
                        "I can't confirm that for him, but I'll pass your message on."};
            case REQUEST:
                return new String[]{"Got it, I'll pass your request on to Fayo.",
                        "Noted! I'll make sure Fayo sees this.",
                        "I'll let Fayo know about that."};
            case WHO:
                return new String[]{"I'm an automated assistant that handles Fayo's messages while he's away.",
                        "I'm Fayo's AI assistant, here to take messages while he's away."};
            default:
                return new String[]{"Got it, I'll pass that on to Fayo.",
                        "Thanks for the message! Fayo will see it when he's back.",
                        "Noted, I'll let Fayo know."};
        }
    }
}
