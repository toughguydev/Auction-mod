package dev.auctionmod.core;

/** Eine erkannte Zahlung eines Spielers an den Streamer. */
public final class Payment {
    public String player;
    public long amount;
    public long time;
    public String raw;

    public Payment() {
    }

    public Payment(String player, long amount, long time, String raw) {
        this.player = player;
        this.amount = amount;
        this.time = time;
        this.raw = raw;
    }

    @Override
    public String toString() {
        return player + " " + Money.dollars(amount);
    }
}
