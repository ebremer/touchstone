package com.ebremer.touchstone.driver.fakes;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

import com.ebremer.touchstone.fixtures.client.RefAdapter;
import com.ebremer.touchstone.fixtures.client.RefLwsClient.Flaw;

/**
 * The reference adapter, but one that answers {@code shutdown} and then exits only when its input ends: an
 * adapter the checker must fail, since a harness that waits for the exit it asked for waits in vain.
 */
public final class LingeringAdapter {

    private LingeringAdapter() {
    }

    public static void main(String[] args) throws IOException {
        InputStream in = System.in;
        RefAdapter.serve(new FilterInputStream(in) {
            @Override
            public void close() {
                // Still to be read to its end.
            }
        }, System.out, Flaw.NONE);
        while (in.read() >= 0) {
            // Until the harness closes it.
        }
        System.exit(0);
    }
}
