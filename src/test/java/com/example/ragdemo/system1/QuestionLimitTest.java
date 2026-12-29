package com.example.ragdemo.system1;

import com.example.ragdemo.keys.KeyStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The site owner's Laya key is shared by all visitors: a limit per visitor and one for everybody together. */
class QuestionLimitTest {

    final KeyStore keys = mock(KeyStore.class);
    final AtomicLong now = new AtomicLong(1_000);
    final QuestionLimit limit = new QuestionLimit(keys, now::get);

    @BeforeEach
    void ownersSpace() {
        when(keys.system1()).thenReturn(new KeyStore.System1("https://owner.hf.space", "t", "k", true));
    }

    @Test
    void oneVisitorGetsThreeQuestionsAMinute_andIsToldWhenToComeBack() {
        for (int i = 0; i < QuestionLimit.PER_VISITOR; i++) assertThat(limit.tryAsk("a")).isZero();
        now.addAndGet(20_000);
        assertThat(limit.tryAsk("a")).isEqualTo(40);
        assertThat(limit.tryAsk("b")).isZero();   // another visitor may still ask

        now.addAndGet(40_000);
        assertThat(limit.tryAsk("a")).isZero();
    }

    @Test
    void allVisitorsTogetherGetFive() {
        for (int i = 0; i < QuestionLimit.TOTAL; i++) assertThat(limit.tryAsk("visitor " + i)).isZero();
        assertThat(limit.tryAsk("one more")).isEqualTo(60);
        now.addAndGet(QuestionLimit.WINDOW_MS);
        assertThat(limit.tryAsk("one more")).isZero();
    }

    @Test
    void anAddressOfYourOwnIsNotLimited() {
        when(keys.system1()).thenReturn(new KeyStore.System1("http://localhost:8000", "", "", false));
        for (int i = 0; i < 20; i++) assertThat(limit.tryAsk("a")).isZero();
    }
}
