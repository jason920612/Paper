package io.akarin.server.parallel;

final class ParallelWorldConfig {
    static final boolean ENABLED = Boolean.getBoolean("akarin.parallelWorld");
    static final boolean DEBUG_LOG = Boolean.getBoolean("akarin.parallelWorldDebug");
    static final long TASK_TIMEOUT_MILLIS = Long.getLong("akarin.parallelWorldTimeout", 30_000L);

    private ParallelWorldConfig() {
    }
}
