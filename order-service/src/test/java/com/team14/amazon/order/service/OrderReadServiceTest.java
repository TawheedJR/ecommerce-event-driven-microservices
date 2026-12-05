package com.team14.amazon.order.service;

import com.team14.amazon.order.repository.OrderItemRepository;
import com.team14.amazon.order.repository.OrderRepository;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrderReadServiceTest {

    private final OrderRepository orderRepository = mock(OrderRepository.class);
    private final OrderReadService service = new OrderReadService(orderRepository, mock(OrderItemRepository.class));

    @Test
    void deliveredCountsCoverEveryRequestedUserIncludingThoseWithNoOrders() {
        when(orderRepository.getDeliveredOrderCountsForUsers(List.of(1L, 2L, 3L)))
                .thenReturn(List.<Object[]>of(new Object[]{1L, 4L}, new Object[]{3, 1}));

        Map<Long, Long> counts = service.getDeliveredOrderCounts(List.of(1L, 2L, 3L));

        assertThat(counts).containsExactlyInAnyOrderEntriesOf(Map.of(1L, 4L, 2L, 0L, 3L, 1L));
    }

    @Test
    void emptyRequestDoesNotQueryTheDatabase() {
        assertThat(service.getDeliveredOrderCounts(List.of())).isEmpty();
        verify(orderRepository, never()).getDeliveredOrderCountsForUsers(any());
    }
}
