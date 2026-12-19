package dev.buildsamples.client.ui;

import dev.buildsamples.api.BuildingSample;

final class SampleDeleteConfirmation {
    private BuildingSample pending;

    boolean isPending() {
        return pending != null;
    }

    void cancel() {
        pending = null;
    }

    void cancelIfChanged(BuildingSample current) {
        if (pending != current) {
            cancel();
        }
    }

    boolean click(BuildingSample current) {
        BuildingSample expected = pending;
        pending = expected == null ? current : null;
        return expected != null && expected == current;
    }
}
