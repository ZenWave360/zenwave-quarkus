package io.zenwave360.sdk.e2e;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Command results on Quarkus (spec:dsl-kotlin/command-outcomes#co-r12, #co-r13, #co-r15): fresh generation, then the
 * generated voidPayment is given a body (VOID_FAILED + VoidFailedException, PaymentNotFoundException) and, with Docker,
 * PaymentsCommandOutcomesTest proves the commit without rollback and the Problem Details responses.
 */
class TestPaymentsCommandOutcomesProject {

    private static final String BASE = "target/projects/payments-command-outcomes-quarkus/src/main/java/io/zenwave360/example/payments/";

    @Test
    void generatesCommandResultsAndMapsErrorsToProblemDetails() throws Exception {
        var project = ScaffoldProject.copy("payments-command-outcomes-quarkus", "zdl/payments-command-outcomes.zdl");
        ScaffoldProject.assertSuccess(project.mvn(true, "test-compile"));

        String mappers = Files.readString(Path.of(BASE, "adapters/web/ErrorsExceptionMappers.java"));
        assertTrue(mappers.contains("return problem(409, \"VoidFailed\", e.getMessage(), e.getError());"), mappers);
        assertTrue(mappers.contains("return problem(404, \"PaymentNotFound\", e.getMessage(), null);"), mappers);
        assertTrue(mappers.contains("return problem(422, \"NotCancellable\", e.getMessage(), null);"), mappers);
        assertTrue(Files.exists(Path.of(BASE, "core/inbound/errors/VoidFailedException.java")));

        Path impl = Path.of(BASE, "core/application/PaymentServiceImpl.java");
        String source = Files.readString(impl);
        assertTrue(source.contains("@Transactional(dontRollbackOn = {VoidFailedException.class})"), source);
        assertTrue(source.contains("public Long count()"), source);
        assertTrue(source.contains("public byte[] receipt(Long id)"), source);
        Files.writeString(impl, implementVoidPayment(source));

        var tests = ScaffoldProject.dockerAvailable() ? "ArchitectureTest,PaymentsCommandOutcomesTest" : "ArchitectureTest";
        ScaffoldProject.assertSuccess(project.mvn(false, "test", "test=" + tests, "surefire.failIfNoSpecifiedTests=false"));
    }

    /** The developer's part of voidPayment: what the generator leaves as TODO. */
    static String implementVoidPayment(String source) {
        String notFound = "throw new java.util.NoSuchElementException(\"Payment not found with id: \" + id);";
        String todo = "// TODO CUSTOM_REQUIRED: call existingPayment.setStatus(...) with one of VOIDED, VOID_FAILED";
        int start = source.indexOf("public Payment voidPayment(");
        var closing = java.util.regex.Pattern.compile("\\R    }\\R").matcher(source); // generated sources may be CRLF
        int end = closing.find(Math.max(start, 0)) ? closing.start() : -1;
        assertTrue(start > 0 && end > start, source);
        String body = source.substring(start, end);
        assertTrue(body.contains(notFound) && body.contains(todo), body);
        return source.substring(0, start) + body
                .replace(notFound, "throw new PaymentNotFoundException(\"Payment not found with id: \" + id);")
                .replace(todo, """
                        if ("gateway timeout".equals(input.getReason())) {
                                    existingPayment.setStatus(PaymentStatus.VOID_FAILED);
                                    paymentRepository.save(existingPayment);
                                    throw new VoidFailedException(new VoidFailed().setReason(input.getReason()).setRetryable(true), input.getReason());
                                }
                                existingPayment.setStatus(PaymentStatus.VOIDED);""") + source.substring(end);
    }
}
