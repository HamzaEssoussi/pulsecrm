package com.pulsecrm.customer;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.kafka.support.Acknowledgment;

class PredictionEventListenerTest {
    @Test
    void churnScoreUpdateInvalidatesTheScoreCacheAfterPersisting() throws Exception {
        ChurnService churn = mock(ChurnService.class);
        CustomerCache cache = mock(CustomerCache.class);
        Acknowledgment acknowledgment = mock(Acknowledgment.class);
        PredictionEventListener listener = new PredictionEventListener(new ObjectMapper(), churn, cache);

        listener.onPrediction(
                "{\"type\":\"CHURN_SCORE_UPDATED\",\"payload\":{\"customerId\":44,\"score\":81}}",
                acknowledgment);

        InOrder order = inOrder(churn, cache);
        order.verify(churn).applyPrediction(org.mockito.ArgumentMatchers.any());
        order.verify(cache).evictScore(44L);
    }
}
