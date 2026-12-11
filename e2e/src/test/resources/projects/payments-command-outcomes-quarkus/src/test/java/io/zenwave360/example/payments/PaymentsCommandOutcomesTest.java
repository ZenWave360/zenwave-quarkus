package io.zenwave360.example.payments;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.zenwave360.example.payments.core.domain.Payment;
import io.zenwave360.example.payments.core.domain.PaymentStatus;
import io.zenwave360.example.payments.core.outbound.jpa.PaymentRepository;
import jakarta.inject.Inject;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;

/**
 * Hand-written (spec:dsl-kotlin/command-outcomes#co-r12, #co-r15). The e2e test patches the generated
 * PaymentServiceImpl.voidPayment: reason "gateway timeout" saves VOID_FAILED and throws VoidFailedException;
 * a missing payment throws PaymentNotFoundException.
 */
@QuarkusTest
class PaymentsCommandOutcomesTest {

    @TestHTTPResource("/")
    URI base;

    @Inject
    PaymentRepository paymentRepository;

    final HttpClient http = HttpClient.newHttpClient();
    final ObjectMapper json = new ObjectMapper();

    @Test
    void voidFailedCommitsAndAnswers409ProblemWithData() throws Exception {
        Long id = QuarkusTransaction.requiringNew().call(() -> paymentRepository
                .save(new Payment().setStatus(PaymentStatus.AUTHORIZED).setAmount(BigDecimal.TEN).setReference("ref-1"))
                .getId());

        var response = voidPayment(id);

        assertEquals(409, response.statusCode(), response.body());
        assertEquals("application/problem+json", response.headers().firstValue("Content-Type").orElse("").split(";")[0]);
        JsonNode problem = json.readTree(response.body());
        assertEquals("about:blank", problem.path("type").asText());
        assertEquals("VoidFailed", problem.path("title").asText());
        assertEquals("VoidFailed", problem.path("error").asText());
        assertEquals(409, problem.path("status").asInt());
        assertEquals("gateway timeout", problem.path("detail").asText());
        assertEquals("gateway timeout", problem.path("data").path("reason").asText());
        assertEquals(true, problem.path("data").path("retryable").asBoolean());

        // dontRollbackOn: VOID_FAILED was committed although the method threw
        var status = QuarkusTransaction.requiringNew().call(() -> paymentRepository.findById(id).getStatus());
        assertEquals(PaymentStatus.VOID_FAILED, status);
    }

    @Test
    void paymentNotFoundAnswers404ProblemWithoutData() throws Exception {
        var response = voidPayment(Long.MAX_VALUE);

        assertEquals(404, response.statusCode(), response.body());
        JsonNode problem = json.readTree(response.body());
        assertEquals("PaymentNotFound", problem.path("error").asText());
        assertEquals(404, problem.path("status").asInt());
        assertFalse(problem.has("data"), response.body());
    }

    @Test
    void optionalPrimitiveAndBlobAnswer404WhenNull() throws Exception {
        // the generated stubs return null (spec:dsl-kotlin/command-outcomes#co-r13)
        for (String path : new String[] { "payments/1/reference", "payments/1/signed-receipt" }) {
            var response = http.send(HttpRequest.newBuilder(base.resolve(path)).GET().build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(404, response.statusCode(), path + " " + response.body());
        }
    }

    private HttpResponse<String> voidPayment(Long id) throws Exception {
        var request = HttpRequest.newBuilder(base.resolve("payments/" + id + "/void"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"reason\":\"gateway timeout\"}"))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
