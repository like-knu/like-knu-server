package com.woopaca.likeknu.external.slack;

public final class SlackText {

    private SlackText() {
    }

    /** 사용자가 쓴 내용으로 Slack 전체 멘션이나 가짜 링크를 만들지 못하게 한다. */
    public static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
