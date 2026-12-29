package com.example.ragdemo.system1;

import com.example.ragdemo.keys.KeyStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.LongSupplier;

/**
 * How many questions may use the site owner's Laya key: this site is public and has no login. The Space allows this app
 * 60 calls a minute and one question needs up to about 10, so {@value #TOTAL} questions a minute fit, of which one
 * visitor gets at most {@value #PER_VISITOR}. A System 1 address of your own is not limited.
 */
@Component
public class QuestionLimit {

    static final int PER_VISITOR = 3;
    static final int TOTAL = 5;
    static final long WINDOW_MS = 60_000;

    private record Asked(String visitor, long at) {
    }

    private final KeyStore keys;
    private final LongSupplier clock;
    private final Deque<Asked> lastMinute = new ArrayDeque<>();   // oldest first, never more than TOTAL entries

    @Autowired
    public QuestionLimit(KeyStore keys) {
        this(keys, () -> System.nanoTime() / 1_000_000);
    }

    QuestionLimit(KeyStore keys, LongSupplier clock) {
        this.keys = keys;
        this.clock = clock;
    }

    /** 0 = go ahead (the question is counted); otherwise the seconds until this visitor may ask again. */
    public synchronized long tryAsk(String visitor) {
        if (!keys.system1().ownersSpace()) return 0;
        long now = clock.getAsLong();
        while (!lastMinute.isEmpty() && now - lastMinute.peekFirst().at() >= WINDOW_MS) lastMinute.removeFirst();

        long freeAt = lastMinute.size() < TOTAL ? now : lastMinute.peekFirst().at() + WINDOW_MS;
        var mine = lastMinute.stream().filter(a -> a.visitor().equals(visitor)).toList();
        if (mine.size() >= PER_VISITOR) freeAt = Math.max(freeAt, mine.getFirst().at() + WINDOW_MS);
        if (freeAt > now) return (freeAt - now + 999) / 1000;

        lastMinute.addLast(new Asked(visitor, now));
        return 0;
    }
}
