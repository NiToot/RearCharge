package com.tgwgroup.MiRearScreenSwitcher;

import java.io.IOException;

final class SupportCodeWrite {
    @FunctionalInterface
    interface Operation {
        void run() throws IOException;
    }

    private SupportCodeWrite() {}

    static void run(Operation write, Operation discard) throws IOException {
        try {
            write.run();
        } catch (IOException | RuntimeException error) {
            try { discard.run(); }
            catch (IOException | RuntimeException cleanup) { error.addSuppressed(cleanup); }
            throw error;
        }
    }
}
