package com.example.aftersales;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TicketControllerRequestValidationTests {

    @Test
    void explicitTransactionInQuestionRequiresMatchingStructuredField() {
        TicketController controller = new TicketController(
                "tenant-demo", "marketplace", null, null, null);
        MockHttpServletRequest servletRequest = new MockHttpServletRequest();

        assertEquals(HttpStatus.BAD_REQUEST, controller.answer(
                new TicketController.TicketRequest("TXN-0001 支付了吗"),
                servletRequest).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, controller.answer(
                new TicketController.TicketRequest("TXN-0001的订单支付了吗"),
                servletRequest).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, controller.answer(
                new TicketController.TicketRequest("TXN-0001 支付了吗", "TXN-0004"),
                servletRequest).getStatusCode());
    }
}
