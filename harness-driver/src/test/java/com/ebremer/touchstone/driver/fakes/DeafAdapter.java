package com.ebremer.touchstone.driver.fakes;

/**
 * An adapter that says its hello and then reads nothing and says nothing, as one stuck in its client
 * does: once a request fills the pipe to it, whoever writes the request waits.
 */
public final class DeafAdapter {

    private DeafAdapter() {
    }

    public static void main(String[] args) throws InterruptedException {
        System.out.print("{\"hello\": {\"protocol\": \"touchstone-driver/1\", \"client\": {\"name\": \"deaf\"}, "
                + "\"auth\": [\"none\"], \"operations\": [\"read\"]}}\n");
        System.out.flush();
        Thread.sleep(600_000);
    }
}
