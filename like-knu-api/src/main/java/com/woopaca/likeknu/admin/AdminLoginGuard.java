package com.woopaca.likeknu.admin;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * 비밀번호를 계속 넣어 보지 못하도록, 로그인을 여러 번 실패하면 잠시 막는다.
 * 다른 사람이 일부러 틀려도 관리자는 로그인할 수 있게 접속한 곳마다 센다.
 * 접속한 곳을 속이며 시도하는 경우에 대비해 전체 실패 횟수도 넉넉하게 제한한다.
 */
public class AdminLoginGuard {

    static final int MAX_FAILURES = 10;
    static final int MAX_TOTAL_FAILURES = 100;
    static final Duration LOCK_DURATION = Duration.ofMinutes(5);

    private final Map<String, Failures> failuresByClient = new HashMap<>();
    private Failures totalFailures = new Failures(0, Instant.MIN);

    public boolean isLocked(String client) {
        return isLockedAt(client, Instant.now());
    }

    synchronized boolean isLockedAt(String client, Instant now) {
        Failures failures = failuresByClient.get(client);
        return totalFailures.reached(MAX_TOTAL_FAILURES, now)
                || (failures != null && failures.reached(MAX_FAILURES, now));
    }

    public void recordFailure(String client) {
        recordFailureAt(client, Instant.now());
    }

    synchronized void recordFailureAt(String client, Instant now) {
        failuresByClient.values().removeIf(failures -> failures.isExpired(now));
        failuresByClient.put(client, Failures.next(failuresByClient.get(client), now));
        totalFailures = Failures.next(totalFailures, now);
    }

    public synchronized void reset(String client) {
        failuresByClient.remove(client);
    }

    /** @param expiresAt 이때까지 더 실패하지 않으면 처음부터 다시 센다. */
    private record Failures(int count, Instant expiresAt) {

        private static Failures next(Failures previous, Instant now) {
            int count = previous == null || previous.isExpired(now) ? 1 : previous.count + 1;
            return new Failures(count, now.plus(LOCK_DURATION));
        }

        private boolean isExpired(Instant now) {
            return !now.isBefore(expiresAt);
        }

        private boolean reached(int max, Instant now) {
            return count >= max && !isExpired(now);
        }
    }
}
