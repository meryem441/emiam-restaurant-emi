package ma.emi.emiam.controller;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class Session {
    public final String id;
    public final String csrf;
    public volatile Long userId;
    public volatile LocalDateTime derniere;
    public volatile String flashType, flashMsg;
    /** Jetons à usage unique des formulaires de recharge (protection contre le double clic). */
    public final Set<String> jetons = ConcurrentHashMap.newKeySet();

    Session(String id, String csrf, LocalDateTime now) {
        this.id = id;
        this.csrf = csrf;
        this.derniere = now;
    }
}
