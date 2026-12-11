package io.zenwave360.sdk.plugins.quarkus;

import io.zenwave360.sdk.generators.Generator;
import io.zenwave360.sdk.plugins.ErrorsHandlerTemplates;
import io.zenwave360.sdk.plugins.OpenAPIControllersGenerator;
import io.zenwave360.sdk.templating.TemplateInput;
import io.zenwave360.sdk.utils.JSONPath;
import io.zenwave360.sdk.zdl.ProjectTemplates;
import io.zenwave360.sdk.zdl.layouts.ProjectLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static io.zenwave360.sdk.templating.OutputFormatType.JAVA;

/**
 * Quarkus templates for {@code OpenAPIControllersPlugin}, selected with the {@code templates} option.
 *
 * <p>Same target files as
 * {@code ../zenwave-sdk/plugins/customizations/kotlin-backend-application}
 * ({@code OpenAPIControllersKotlinTemplates}), with {@code web/jaxrs} instead of {@code web/{{webFlavor}}}.
 * Generated sources are Java.
 */
public class OpenAPIControllersQuarkusTemplates extends ProjectTemplates implements ErrorsHandlerTemplates {

    /** spec:dsl-kotlin/command-outcomes#co-r15: rendered once, with {@code errors}, when the operations have ZDL errors. */
    public List<TemplateInput> errorsHandlerTemplates = new ArrayList<>();

    @Override
    public List<TemplateInput> getErrorsHandlerTemplates() {
        return errorsHandlerTemplates;
    }

    public boolean includeControllerTests = true;

    public Function<Map<String, Object>, Boolean> skipControllerTests = (model) -> !includeControllerTests;

    public Function<Map<String, Object>, Boolean> skipPatchMap = (model) ->
            JSONPath.get(model, "$.openapi.paths[*].patch", List.of()).isEmpty();

    public OpenAPIControllersQuarkusTemplates() {
        setTemplatesFolder("io/zenwave360/sdk/plugins/quarkus/OpenAPIControllersGenerator");

        var layoutNames = new ProjectLayout();
        this.addTemplate(this.singleTemplates, "src/main/java", "web/common/PatchMap.java",
                layoutNames.adaptersWebCommonPackage, "PatchMap.java", JAVA, skipPatchMap, false);
        this.addTemplate(this.singleTemplates, "src/main/java", "web/mappers/BaseMapper.java",
                layoutNames.adaptersWebMappersCommonPackage, "BaseMapper.java", JAVA, null, false);
        this.addTemplate(this.serviceTemplates, "src/main/java", "web/mappers/ServiceDTOsMapper.java",
                layoutNames.adaptersWebMappersPackage, "{{serviceName}}DTOsMapper.java", JAVA, null, true);
        this.addTemplate(this.serviceTemplates, "src/main/java", "web/jaxrs/ServiceApiController.java",
                layoutNames.adaptersWebPackage, "{{serviceName}}ApiController.java", JAVA, null, false);
        this.addTemplate(this.errorsHandlerTemplates, "src/main/java", "web/jaxrs/ErrorsExceptionMappers.java",
                layoutNames.adaptersWebPackage, "ErrorsExceptionMappers.java", JAVA, null, false);
        this.addTemplate(this.serviceTemplates, "src/test/java", "web/jaxrs/ServiceApiControllerTest.java",
                layoutNames.adaptersWebPackage, "{{serviceName}}ApiControllerTest.java", JAVA, skipControllerTests, true);
    }

    @Override
    public List<Object> getTemplateHelpers(Generator generator) {
        var helpers = new ArrayList<>(super.getTemplateHelpers(generator));
        if (generator instanceof OpenAPIControllersGenerator openAPIControllersGenerator) {
            helpers.add(new OpenAPIControllersQuarkusHelpers(
                    openAPIControllersGenerator.openApiModelNamePrefix, openAPIControllersGenerator.openApiModelNameSuffix));
        }
        return helpers;
    }
}
