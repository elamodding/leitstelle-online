package de.leitstellelive.forum;

import de.leitstellelive.users.SessionUser;

/** Hält fest, was das Team mit Beiträgen anderer macht. Der Admin-Bereich schreibt es ins Audit-Log. */
public interface ForumLog {

    /** @param topic Kennung des Themas */
    void add(SessionUser admin, String action, long topic, String title, Object before, Object after);

    /** Vom Team auf Discord aus. @param admin verknüpftes Spielkonto, {@code null} ohne */
    void addDiscord(Long admin, String name, String action, long topic, String title);
}
