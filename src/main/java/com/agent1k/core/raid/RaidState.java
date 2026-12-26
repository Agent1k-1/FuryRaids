package com.agent1k.core.raid;

import com.google.gson.Gson;

public final class RaidState {
    private static final Gson JSON = new Gson();
    public double shield;
    public double damageRemainder;
    public int protectionHour = -1;
    public long protectionChangedAt;
    public long alarmCycle;
    public long alarmUntil;
    public long shieldNoticeAt;

    public String encode() {
        return JSON.toJson(this);
    }

    public static RaidState decode(String text) {
        RaidState state = text == null || text.isBlank() ? new RaidState() : JSON.fromJson(text, RaidState.class);
        if (state == null || !Double.isFinite(state.shield) || state.shield < 0
                || !Double.isFinite(state.damageRemainder) || state.damageRemainder < 0 || state.damageRemainder >= 1
                || state.protectionHour < -1 || state.protectionHour > 23) {
            throw new IllegalArgumentException("Некорректное состояние рейда");
        }
        return state;
    }

    public RaidState copy() {
        return decode(encode());
    }
}
