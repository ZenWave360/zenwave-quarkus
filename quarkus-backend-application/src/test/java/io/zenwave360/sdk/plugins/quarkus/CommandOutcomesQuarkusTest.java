package io.zenwave360.sdk.plugins.quarkus;

import io.zenwave360.sdk.MainGenerator;
import io.zenwave360.sdk.Plugin;
import io.zenwave360.sdk.options.PersistenceType;
import io.zenwave360.sdk.options.ProgrammingStyle;
import io.zenwave360.sdk.plugins.BackendApplicationDefaultPlugin;
import io.zenwave360.sdk.plugins.OpenAPIControllersPlugin;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Command results with the Quarkus templates: spec:dsl-kotlin/command-outcomes#co-r8, #co-r12, #co-r13, #co-r15. */
class CommandOutcomesQuarkusTest {

    private static final String ZDL = "zdl/payments-command-outcomes.zdl";
    private static final String BASE = "src/main/java/io/zenwave360/example/payments/";

    @Test
    void generatesExceptionsThrowsDontRollbackOnAndPrimitiveReturns() throws Exception {
        String target = "target/payments-backend";
        generateBackend("classpath:" + ZDL, target);

        String voidFailed = Files.readString(Path.of(target, BASE, "core/inbound/errors/VoidFailedException.java"));
        assertTrue(voidFailed.contains("public class VoidFailedException extends RuntimeException"), voidFailed);
        assertTrue(voidFailed.contains("public VoidFailedException(io.zenwave360.example.payments.core.inbound.dtos.VoidFailed error, String message)"), voidFailed);
        assertTrue(voidFailed.contains("getError()"), voidFailed);
        String notFound = Files.readString(Path.of(target, BASE, "core/inbound/errors/PaymentNotFoundException.java"));
        assertTrue(notFound.contains("public PaymentNotFoundException(String message)"), notFound);
        assertFalse(notFound.contains("getError()"), notFound);

        String port = Files.readString(Path.of(target, BASE, "core/inbound/PaymentService.java"));
        assertTrue(port.contains("import io.zenwave360.example.payments.core.inbound.errors.*;"), port);
        assertTrue(port.contains("@throws VoidFailedException VoidFailed, the transaction commits"), port);
        assertTrue(port.contains("@throws NotCancellableException NotCancellable"), port);
        assertTrue(port.contains("Long count();"), port);
        assertTrue(port.contains("byte[] receipt(Long id);"), port);

        String impl = Files.readString(Path.of(target, BASE, "core/application/PaymentServiceImpl.java"));
        assertTrue(impl.contains("@Transactional(dontRollbackOn = {VoidFailedException.class})"), impl);
        assertEquals(1, impl.split("dontRollbackOn").length - 1, impl);
        assertFalse(impl.contains("paymentServiceMapper.asLong"), impl);
        // optional primitive / Blob returns: Quarkus signatures drop Optional, so the stub returns null
        assertTrue(impl.contains("public String findReference(Long id)"), impl);
        assertTrue(impl.contains("public byte[] findSignedReceipt(Long id)"), impl);
        assertFalse(impl.contains("Optional.empty()"), impl);
        // CO-Q4: an undeclared rejected transition keeps IllegalStateException
        String transitions = Files.readString(Path.of(target, BASE, "core/domain/PaymentTransitions.java"));
        assertTrue(transitions.contains("IllegalStateException"), transitions);
    }

    @Test
    void generatesProblemDetailsMappersAndPrimitiveResources() throws Exception {
        String target = "target/payments-web";
        Plugin plugin = new OpenAPIControllersPlugin()
                .withApiFile("classpath:openapi/payments-command-outcomes-openapi.yml")
                .withOption("zdlFile", "classpath:" + ZDL)
                .withOption("templates", "new " + OpenAPIControllersQuarkusTemplates.class.getName())
                .withOption("basePackage", "io.zenwave360.example.payments")
                .withOption("openApiModelNameSuffix", "DTO")
                .withOption("style", ProgrammingStyle.imperative)
                .withOption("forceOverwrite", true)
                .withOption("haltOnFailFormatting", false)
                .withTargetFolder(target);
        new MainGenerator().generate(plugin);

        String mappers = Files.readString(Path.of(target, BASE, "adapters/web/ErrorsExceptionMappers.java"));
        assertTrue(mappers.contains("@ServerExceptionMapper"), mappers);
        assertTrue(mappers.contains("return problem(409, \"VoidFailed\", e.getMessage(), e.getError());"), mappers);
        assertTrue(mappers.contains("return problem(404, \"PaymentNotFound\", e.getMessage(), null);"), mappers);
        assertTrue(mappers.contains("return problem(422, \"NotCancellable\", e.getMessage(), null);"), mappers);
        assertTrue(mappers.contains(".type(\"application/problem+json\")"), mappers);

        String controller = Files.readString(Path.of(target, BASE, "adapters/web/PaymentApiController.java"));
        assertTrue(controller.contains("var result = paymentService.count();"), controller);
        assertTrue(controller.contains("return Response.status(200).entity(result).build();"), controller);
        assertTrue(controller.contains(".type(MediaType.APPLICATION_OCTET_STREAM)"), controller);
        assertTrue(controller.contains(".entity(bytes)"), controller);
        // optional primitive / Blob: null -> 404
        assertTrue(controller.contains("if (result == null) {"), controller);
        assertTrue(controller.contains("if (bytes == null) {"), controller);
        assertFalse(controller.contains(".orElseGet("), controller);
        assertFalse(controller.contains("bytes.get()"), controller);
    }

    @Test
    void noMappersWithoutErrors() throws Exception {
        String target = "target/orders-web-no-errors";
        Plugin plugin = new OpenAPIControllersPlugin()
                .withApiFile("classpath:openapi/openapi.yml")
                .withOption("zdlFile", "classpath:zdl/customer-address-relational.zdl")
                .withOption("templates", "new " + OpenAPIControllersQuarkusTemplates.class.getName())
                .withOption("basePackage", "io.example.orders")
                .withOption("openApiModelNameSuffix", "DTO")
                .withOption("forceOverwrite", true)
                .withOption("haltOnFailFormatting", false)
                .withTargetFolder(target);
        new MainGenerator().generate(plugin);
        assertFalse(Files.exists(Path.of(target, "src/main/java/io/example/orders/adapters/web/ErrorsExceptionMappers.java")));
    }

    /** CO-R8: adding or removing @success/@failure changes no generated file. */
    @Test
    void outcomesChangeNoGeneratedFile() throws Exception {
        String zdl;
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(ZDL)) {
            zdl = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        String stripped = zdl.replaceAll("(?m)^\\s*@(success|failure)\\(.*\\)\\s*$\\R", "");
        assertNotEquals(zdl, stripped);
        assertFalse(stripped.contains("@success("));
        assertFalse(stripped.contains("@failure("));

        Path dir = Files.createDirectories(Path.of("target/co-r8"));
        Files.writeString(dir.resolve("with.zdl"), zdl);
        Files.writeString(dir.resolve("without.zdl"), stripped);
        generateBackend(dir.resolve("with.zdl").toString(), "target/co-r8/with");
        generateBackend(dir.resolve("without.zdl").toString(), "target/co-r8/without");

        Map<String, String> with = files(Path.of("target/co-r8/with"));
        Map<String, String> without = files(Path.of("target/co-r8/without"));
        assertFalse(with.isEmpty());
        assertEquals(with.keySet(), without.keySet());
        with.forEach((file, content) -> assertEquals(content, without.get(file), file));
    }

    private static void generateBackend(String zdlFile, String target) throws Exception {
        Plugin plugin = new BackendApplicationDefaultPlugin()
                .withZdlFile(zdlFile)
                .withTargetFolder(target)
                .withOption("templates", "new " + BackendApplicationQuarkusTemplates.class.getName())
                .withOption("basePackage", "io.zenwave360.example.payments")
                .withOption("persistence", PersistenceType.jpa)
                .withOption("style", ProgrammingStyle.imperative)
                .withOption("forceOverwrite", true)
                .withOption("haltOnFailFormatting", false);
        new MainGenerator().generate(plugin);
    }

    private static Map<String, String> files(Path root) throws Exception {
        Map<String, String> files = new TreeMap<>();
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                files.put(root.relativize(file).toString().replace('\\', '/'), Files.readString(file));
            }
        }
        return files;
    }
}
