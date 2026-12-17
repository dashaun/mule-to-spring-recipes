package dev.dashaun.rewrite;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.openrewrite.ExecutionContext;
import org.openrewrite.Option;
import org.openrewrite.ScanningRecipe;
import org.openrewrite.SourceFile;
import org.openrewrite.Tree;
import org.openrewrite.TreeVisitor;
import org.openrewrite.java.JavaParser;
import org.openrewrite.text.PlainTextParser;
import org.openrewrite.xml.XmlIsoVisitor;
import org.openrewrite.xml.tree.Content;
import org.openrewrite.xml.tree.Xml;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MigrateMuleToSpringBoot extends ScanningRecipe<MigrateMuleToSpringBoot.Accumulator> {

    private static final String MULE_SOURCE_DIR = "src/main/mule/";
    private static final String RESOURCES_DIR = "src/main/resources/";
    private static final String MULE_ARTIFACT_DESCRIPTOR = "mule-artifact.json";
    private static final String FALLBACK_PORT = "8081";
    private static final Set<String> HTTP_METHODS =
            Set.of("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "TRACE");
    private static final String ALL_HTTP_METHODS = "HttpMethod.GET, HttpMethod.HEAD, HttpMethod.POST, HttpMethod.PUT, "
            + "HttpMethod.PATCH, HttpMethod.DELETE, HttpMethod.OPTIONS";

    private static final Pattern PROPERTY_PLACEHOLDER = Pattern.compile("^\\$\\{([^}:]+)(?::([^}]*))?}$");

    private static final Pattern DW_STRING_LITERAL = Pattern.compile("^\"((?:[^\"\\\\$]|\\\\.)*)\"$|^'((?:[^'\\\\$]|\\\\.)*)'$");

    private static final String DEFAULT_BASE_PACKAGE = "dev.dashaun.spring";
    private static final String APPLICATION_PROPERTIES_PATH = "src/main/resources/application.properties";

    private static final Pattern COMPLEX_DW_KEYWORDS = Pattern.compile(
            "\\b(map|filter|reduce|flatten|groupBy|orderBy|distinctBy|pluck|fun|var|if|else|match|case|payload|vars|attributes|lookup|read|write|using|do)\\b"
    );

    private static final Pattern SIMPLE_KV_PATTERN = Pattern.compile(
            "^(?:\"([^\"]+)\"|([A-Za-z_][A-Za-z0-9_]*))\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"$"
    );

    private static final String[] SPRING_INTEGRATION_STUBS = {
            """
            package org.springframework.boot;
            public class SpringApplication {
                public static void run(Class<?> primarySource, String... args) {}
            }
            """,
            """
            package org.springframework.boot.autoconfigure;
            import java.lang.annotation.*;
            @Target(ElementType.TYPE)
            @Retention(RetentionPolicy.RUNTIME)
            public @interface SpringBootApplication {}
            """,
            """
            package org.springframework.context.annotation;
            import java.lang.annotation.*;
            @Target(ElementType.TYPE)
            @Retention(RetentionPolicy.RUNTIME)
            public @interface Configuration {}
            """,
            """
            package org.springframework.context.annotation;
            import java.lang.annotation.*;
            @Target(ElementType.METHOD)
            @Retention(RetentionPolicy.RUNTIME)
            public @interface Bean {}
            """,
            """
            package org.springframework.http;
            public final class HttpMethod {
                public static final HttpMethod GET = new HttpMethod();
                public static final HttpMethod HEAD = new HttpMethod();
                public static final HttpMethod POST = new HttpMethod();
                public static final HttpMethod PUT = new HttpMethod();
                public static final HttpMethod PATCH = new HttpMethod();
                public static final HttpMethod DELETE = new HttpMethod();
                public static final HttpMethod OPTIONS = new HttpMethod();
                public static final HttpMethod TRACE = new HttpMethod();
            }
            """,
            """
            package org.springframework.messaging;
            import java.util.Map;
            public interface Message<T> {
                T getPayload();
                MessageHeaders getHeaders();
            }
            """,
            """
            package org.springframework.messaging;
            import java.util.HashMap;
            public class MessageHeaders extends HashMap<String, Object> {}
            """,
            """
            package org.springframework.integration.core;
            import org.springframework.messaging.MessageHeaders;
            @FunctionalInterface
            public interface GenericHandler<P> {
                Object handle(P payload, MessageHeaders headers);
            }
            """,
            """
            package org.springframework.integration.handler;
            public class LoggingHandler {
                public enum Level { FATAL, ERROR, WARN, INFO, DEBUG, TRACE }
            }
            """,
            """
            package org.springframework.integration.dsl;
            public abstract class MessagingGatewaySpec<S extends MessagingGatewaySpec<S, G>, G> {}
            """,
            """
            package org.springframework.integration.dsl;
            import org.springframework.integration.core.GenericHandler;
            import org.springframework.integration.handler.LoggingHandler;
            import org.springframework.messaging.Message;
            import java.util.function.Function;
            import java.util.function.Consumer;
            public final class IntegrationFlowBuilder {
                public <P> IntegrationFlowBuilder log(LoggingHandler.Level level, Function<Message<P>, Object> function) {
                    return this;
                }
                public <P> IntegrationFlowBuilder handle(GenericHandler<P> handler) {
                    return this;
                }
                public IntegrationFlowBuilder handle(MessageHandlerSpec<?, ?> handlerSpec) {
                    return this;
                }
                public IntegrationFlowBuilder gateway(String requestChannel) {
                    return this;
                }
                public IntegrationFlowBuilder enrichHeaders(Consumer<HeaderEnricherSpec> headerEnricher) {
                    return this;
                }
                public IntegrationFlowBuilder headerFilter(String... headersToRemove) {
                    return this;
                }
                public IntegrationFlowBuilder split() {
                    return this;
                }
                public IntegrationFlowBuilder aggregate() {
                    return this;
                }
                public IntegrationFlowBuilder bridge() {
                    return this;
                }
                public <P, T> IntegrationFlowBuilder route(Class<P> expectedType, Function<P, T> router,
                        Consumer<RouterSpec<T>> routerConfigurer) {
                    return this;
                }
                public IntegrationFlow get() {
                    return null;
                }
            }
            """,
            """
            package org.springframework.integration.dsl;
            public class RouterSpec<K> {
                public RouterSpec<K> resolutionRequired(boolean resolutionRequired) {
                    return this;
                }
                public RouterSpec<K> subFlowMapping(K key, IntegrationFlow subFlow) {
                    return this;
                }
                public RouterSpec<K> defaultSubFlowMapping(IntegrationFlow subFlow) {
                    return this;
                }
                public RouterSpec<K> defaultOutputToParentFlow() {
                    return this;
                }
            }
            """,
            """
            package org.springframework.integration.dsl;
            public abstract class MessageHandlerSpec<S extends MessageHandlerSpec<S, H>, H> {}
            """,
            """
            package org.springframework.integration.dsl;
            import org.springframework.messaging.Message;
            import java.util.function.Function;
            public class HeaderEnricherSpec {
                public <V> HeaderEnricherSpec header(String name, V value, Boolean overwrite) {
                    return this;
                }
                public <P> HeaderEnricherSpec headerFunction(String name, Function<Message<P>, Object> function,
                        Boolean overwrite) {
                    return this;
                }
            }
            """,
            """
            package org.springframework.integration.dsl;
            @FunctionalInterface
            public interface IntegrationFlow {
                void configure(IntegrationFlowBuilder flow);
                static IntegrationFlowBuilder from(MessagingGatewaySpec<?, ?> gatewaySpec) {
                    return new IntegrationFlowBuilder();
                }
            }
            """,
            """
            package org.springframework.integration.http.dsl;
            import org.springframework.http.HttpMethod;
            import org.springframework.integration.dsl.MessageHandlerSpec;
            public class HttpMessageHandlerSpec extends MessageHandlerSpec<HttpMessageHandlerSpec, Object> {
                public HttpMessageHandlerSpec httpMethod(HttpMethod httpMethod) {
                    return this;
                }
                public HttpMessageHandlerSpec expectedResponseType(Class<?> expectedResponseType) {
                    return this;
                }
            }
            """,
            """
            package org.springframework.integration.http.dsl;
            import org.springframework.http.HttpMethod;
            import org.springframework.integration.dsl.MessagingGatewaySpec;
            import java.util.function.Consumer;
            public abstract class HttpInboundEndpointSupportSpec<S extends HttpInboundEndpointSupportSpec<S, E>, E>
                    extends MessagingGatewaySpec<S, E> {
                public S requestMapping(Consumer<RequestMappingSpec> requestMapping) {
                    return null;
                }
                public static final class RequestMappingSpec {
                    public RequestMappingSpec methods(HttpMethod... methods) {
                        return this;
                    }
                    public RequestMappingSpec produces(String... produces) {
                        return this;
                    }
                }
            }
            """,
            """
            package org.springframework.integration.http.dsl;
            public class HttpRequestHandlerEndpointSpec
                    extends HttpInboundEndpointSupportSpec<HttpRequestHandlerEndpointSpec, Object> {}
            """,
            """
            package org.springframework.integration.http.dsl;
            public final class Http {
                public static HttpRequestHandlerEndpointSpec inboundGateway(String... path) {
                    return new HttpRequestHandlerEndpointSpec();
                }
                public static HttpMessageHandlerSpec outboundGateway(String uri) {
                    return new HttpMessageHandlerSpec();
                }
            }
            """
    };

    @Option(displayName = "Delete migrated Mule files",
            description = "Delete `src/main/mule/**` and `mule-artifact.json` after migration. Files are only deleted "
                    + "when every Mule flow migrated without a manual-review TODO, so no flow logic is lost.",
            required = false)
    private final Boolean deleteMigratedMuleFiles;

    public MigrateMuleToSpringBoot() {
        this(null);
    }

    @JsonCreator
    public MigrateMuleToSpringBoot(@JsonProperty("deleteMigratedMuleFiles") Boolean deleteMigratedMuleFiles) {
        this.deleteMigratedMuleFiles = deleteMigratedMuleFiles;
    }

    public Boolean getDeleteMigratedMuleFiles() {
        return deleteMigratedMuleFiles;
    }

    @Override
    public String getDisplayName() {
        return "Migrate Mule 4 XML flows to Spring Integration Java DSL";
    }

    @Override
    public String getDescription() {
        return "Scans Mule 4 XML configuration files to extract HTTP listeners, loggers, and payload transforms, "
                + "and generates a standalone Spring Boot application, Spring Integration IntegrationFlow configuration, "
                + "and application.properties.";
    }

    public static class Accumulator {
        boolean foundMuleConfig;
        String basePackage;
        final Set<String> existingPaths = new HashSet<>();
        final Map<String, String> listenerPortsByConfig = new LinkedHashMap<>();
        String defaultPort;
        String artifactId;
        final Map<String, String> basePathsByConfig = new LinkedHashMap<>();
        final List<MuleFlow> flows = new ArrayList<>();
        final List<String> unmigratedFlows = new ArrayList<>();
        final List<String> configurationPropertyFiles = new ArrayList<>();
        final Map<String, Map<String, String>> resourceProperties = new LinkedHashMap<>();
        final Map<String, RequestConfig> requestConfigs = new LinkedHashMap<>();
        boolean prepared;

        boolean everyFlowMigrated() {
            return unmigratedFlows.isEmpty() && flows.stream().noneMatch(MuleFlow::needsManualReview);
        }
    }

    record RequestConfig(String protocol, String host, String port, String basePath) {
    }

    static class MuleFlow {
        String name;
        String beanName;
        /** A sub-flow, or a flow with no source, that other flows call through flow-ref. */
        boolean callable;
        String configRef;
        String path;
        String fullPath;
        String allowedMethods;
        final List<Step> steps = new ArrayList<>();
        final List<String> unsupportedElements = new ArrayList<>();

        boolean needsManualReview() {
            return !unsupportedElements.isEmpty() || anyNeedsReview(steps);
        }

        private static boolean anyNeedsReview(List<Step> steps) {
            return steps.stream().anyMatch(step -> step.complexDataWeave || step.loggerNeedsReview
                    || step.reviewNote != null || step.nestedStepLists().stream().anyMatch(MuleFlow::anyNeedsReview));
        }
    }

    enum StepKind { LOG, PAYLOAD, FLOW_REF, HTTP_REQUEST, SET_VARIABLE, FOREACH, CHOICE }

    static class ChoiceBranch {
        String expression;
        String condition;
        final List<Step> steps = new ArrayList<>();
    }

    static class Step {
        StepKind kind;
        String loggerLevel;
        String loggerMessage;
        String loggerJavaExpression;
        boolean loggerNeedsReview;
        String sourceElement;
        String rawDataWeave;
        String literalPayload;
        final Map<String, String> staticJsonPayload = new LinkedHashMap<>();
        boolean complexDataWeave;
        /** When set, the step is rendered with this manual-review TODO and the Mule files are kept. */
        String reviewNote;
        String flowRefTarget;
        String requestConfigRef;
        String requestUrl;
        String requestPath;
        String requestMethod;
        final List<String> requestChildren = new ArrayList<>();
        String variableName;
        String variableValueJava;
        boolean variableIsFunction;
        final List<Step> children = new ArrayList<>();
        final List<ChoiceBranch> branches = new ArrayList<>();
        List<Step> otherwise;

        List<List<Step>> nestedStepLists() {
            List<List<Step>> lists = new ArrayList<>();
            lists.add(children);
            branches.forEach(branch -> lists.add(branch.steps));
            if (otherwise != null) {
                lists.add(otherwise);
            }
            return lists;
        }

        void addReviewNote(String note) {
            reviewNote = reviewNote == null ? note : reviewNote + " " + note;
        }
    }

    @Override
    public Accumulator getInitialValue(ExecutionContext ctx) {
        return new Accumulator();
    }

    @Override
    public TreeVisitor<?, ExecutionContext> getScanner(Accumulator acc) {
        return new TreeVisitor<SourceFile, ExecutionContext>() {
            @Override
            public SourceFile visit(Tree tree, ExecutionContext ctx) {
                if (!(tree instanceof SourceFile sourceFile)) {
                    return (SourceFile) tree;
                }
                String normalizedPath = normalize(sourceFile.getSourcePath());
                acc.existingPaths.add(normalizedPath);
                if (isBuildOutput(normalizedPath)) {
                    return sourceFile;
                }

                if (sourceFile instanceof Xml.Document doc) {
                    if ("pom.xml".equals(normalizedPath) && acc.basePackage == null) {
                        doc.getRoot().getChildValue("groupId")
                                .map(String::trim)
                                .filter(g -> !g.isEmpty())
                                .ifPresent(groupId -> acc.basePackage = sanitizePackage(groupId) + ".spring");
                        doc.getRoot().getChildValue("artifactId")
                                .map(String::trim)
                                .filter(a -> !a.isEmpty())
                                .ifPresent(artifactId -> acc.artifactId = artifactId);
                    } else if (isMuleSource(normalizedPath) && "mule".equals(doc.getRoot().getName())) {
                        acc.foundMuleConfig = true;
                        new MuleXmlScanner(acc).visit(doc, ctx);
                    }
                } else if (isUnder(normalizedPath, RESOURCES_DIR)) {
                    if (normalizedPath.endsWith(".properties")) {
                        acc.resourceProperties.put(normalizedPath, parseProperties(sourceFile.printAll()));
                    } else if (normalizedPath.endsWith(".yaml") || normalizedPath.endsWith(".yml")) {
                        acc.resourceProperties.put(normalizedPath, parseSimpleYaml(sourceFile.printAll()));
                    }
                }
                return sourceFile;
            }
        };
    }

    private static String normalize(Path path) {
        return path.toString().replace('\\', '/');
    }

    private static boolean isUnder(String normalizedPath, String dir) {
        return normalizedPath.startsWith(dir) || normalizedPath.contains("/" + dir);
    }

    private static boolean isBuildOutput(String normalizedPath) {
        return normalizedPath.startsWith("target/") || normalizedPath.contains("/target/");
    }

    private static boolean isMuleSource(String normalizedPath) {
        return isUnder(normalizedPath, MULE_SOURCE_DIR) && normalizedPath.endsWith(".xml");
    }

    private static boolean isMuleArtifactDescriptor(String normalizedPath) {
        return normalizedPath.equals(MULE_ARTIFACT_DESCRIPTOR) || normalizedPath.endsWith("/" + MULE_ARTIFACT_DESCRIPTOR);
    }

    private static String sanitizePackage(String groupId) {
        String[] segments = groupId.split("\\.");
        List<String> clean = new ArrayList<>();
        for (String seg : segments) {
            String normalized = seg.replaceAll("[^A-Za-z0-9_]", "").toLowerCase(Locale.ROOT);
            if (!normalized.isEmpty()) {
                if (!Character.isJavaIdentifierStart(normalized.charAt(0))) {
                    normalized = "_" + normalized;
                }
                clean.add(normalized);
            }
        }
        return clean.isEmpty() ? "dev.dashaun" : String.join(".", clean);
    }

    private static class MuleXmlScanner extends XmlIsoVisitor<ExecutionContext> {
        private final Accumulator acc;

        MuleXmlScanner(Accumulator acc) {
            this.acc = acc;
        }

        @Override
        public Xml.Tag visitTag(Xml.Tag tag, ExecutionContext ctx) {
            String tagName = tag.getName();
            switch (tagName) {
                case "http:listener-config" -> scanListenerConfig(tag);
                case "configuration-properties" ->
                        getAttribute(tag, "file").ifPresent(acc.configurationPropertyFiles::add);
                case "http:request-config" -> scanRequestConfig(tag);
                case "flow" -> scanFlow(tag);
                case "sub-flow" -> scanCallableFlow(getAttribute(tag, "name").orElse("sub-flow"), tag.getChildren());
                default -> {
                    // other global elements carry no flow logic
                }
            }
            return super.visitTag(tag, ctx);
        }

        private void scanListenerConfig(Xml.Tag tag) {
            String configName = getAttribute(tag, "name").orElse("default");
            getAttribute(tag, "basePath")
                    .filter(basePath -> !basePath.isBlank())
                    .ifPresent(basePath -> acc.basePathsByConfig.put(configName, basePath.trim()));
            String port = getAttribute(tag, "port").orElse(null);
            if (port == null) {
                port = findChildTag(tag, "http:listener-connection")
                        .flatMap(conn -> getAttribute(conn, "port"))
                        .orElse(null);
            }
            if (port != null && !port.isBlank()) {
                acc.listenerPortsByConfig.put(configName, port.trim());
                if (acc.defaultPort == null) {
                    acc.defaultPort = port.trim();
                }
            }
        }

        private void scanRequestConfig(Xml.Tag tag) {
            String configName = getAttribute(tag, "name").orElse("default");
            Optional<Xml.Tag> connection = findChildTag(tag, "http:request-connection");
            acc.requestConfigs.put(configName, new RequestConfig(
                    connection.flatMap(c -> getAttribute(c, "protocol")).orElse("HTTP"),
                    connection.flatMap(c -> getAttribute(c, "host")).orElse(null),
                    connection.flatMap(c -> getAttribute(c, "port")).orElse(null),
                    getAttribute(tag, "basePath").orElse(null)));
        }

        private void scanFlow(Xml.Tag tag) {
            String flowName = getAttribute(tag, "name").orElse("flow");
            List<Xml.Tag> processors = tag.getChildren();
            if (processors.isEmpty() || !"http:listener".equals(processors.get(0).getName())) {
                if (!processors.isEmpty() && isSourceElement(processors.get(0).getName())) {
                    acc.unmigratedFlows.add(flowName);
                } else {
                    // A flow with no source only runs when another flow calls it, like a sub-flow.
                    scanCallableFlow(flowName, processors);
                }
                return;
            }

            MuleFlow flow = new MuleFlow();
            flow.name = flowName;
            Xml.Tag listener = processors.get(0);
            flow.configRef = getAttribute(listener, "config-ref").orElse(null);
            flow.path = getAttribute(listener, "path").orElse("/");
            flow.allowedMethods = getAttribute(listener, "allowedMethods").orElse(null);
            for (Xml.Tag listenerChild : listener.getChildren()) {
                flow.unsupportedElements.add(listenerChild.getName());
            }
            translateProcessors(processors.subList(1, processors.size()), flow, flow.steps);
            acc.flows.add(flow);
        }

        private void scanCallableFlow(String flowName, List<Xml.Tag> processors) {
            MuleFlow flow = new MuleFlow();
            flow.name = flowName;
            flow.callable = true;
            translateProcessors(processors, flow, flow.steps);
            acc.flows.add(flow);
        }

        private static void translateProcessors(List<Xml.Tag> processors, MuleFlow flow, List<Step> into) {
            for (Xml.Tag processor : processors) {
                switch (processor.getName()) {
                    case "logger" -> {
                        Step step = new Step();
                        step.kind = StepKind.LOG;
                        step.loggerLevel = getAttribute(processor, "level").orElse("INFO");
                        step.loggerMessage = getAttribute(processor, "message").orElse(null);
                        if (step.loggerMessage != null && !step.loggerMessage.isBlank()) {
                            translateLoggerMessage(step);
                            into.add(step);
                        }
                    }
                    case "set-payload" -> {
                        Step step = payloadStep("set-payload");
                        analyzeSetPayloadValue(getAttribute(processor, "value").orElse(""), step);
                        into.add(step);
                    }
                    case "ee:transform" -> {
                        for (Xml.Tag part : processor.getChildren()) {
                            if (!"ee:message".equals(part.getName())) {
                                flow.unsupportedElements.add(part.getName());
                            }
                        }
                        Step step = payloadStep("ee:transform");
                        String dw = findDescendantTag(processor, "ee:set-payload")
                                .map(MigrateMuleToSpringBoot::extractTextContent)
                                .orElse("");
                        step.rawDataWeave = dw;
                        analyzeDataWeave(dw, step);
                        into.add(step);
                    }
                    case "flow-ref" -> {
                        Step step = new Step();
                        step.kind = StepKind.FLOW_REF;
                        step.flowRefTarget = getAttribute(processor, "name").orElse("");
                        into.add(step);
                    }
                    case "http:request" -> into.add(httpRequestStep(processor));
                    case "set-variable" -> into.add(setVariableStep(processor));
                    case "foreach" -> {
                        Step step = new Step();
                        step.kind = StepKind.FOREACH;
                        String collection = getAttribute(processor, "collection").orElse("#[payload]").trim();
                        if (!collection.equals("#[payload]")) {
                            step.addReviewNote("foreach collection " + collection
                                    + " is not translated: split() iterates over the payload.");
                        }
                        translateProcessors(processor.getChildren(), flow, step.children);
                        if (step.children.stream().anyMatch(child -> child.kind != StepKind.LOG
                                && child.kind != StepKind.SET_VARIABLE)) {
                            step.addReviewNote("Mule restores the original payload after foreach, "
                                    + "but aggregate() returns the processed items.");
                        }
                        into.add(step);
                    }
                    case "choice" -> into.add(choiceStep(processor, flow));
                    default -> flow.unsupportedElements.add(processor.getName());
                }
            }
        }

        private static Step choiceStep(Xml.Tag processor, MuleFlow flow) {
            Step step = new Step();
            step.kind = StepKind.CHOICE;
            for (Xml.Tag route : processor.getChildren()) {
                if ("when".equals(route.getName())) {
                    ChoiceBranch branch = new ChoiceBranch();
                    branch.expression = getAttribute(route, "expression").orElse("").trim();
                    branch.condition = translateCondition(branch.expression);
                    if (branch.condition == null) {
                        branch.condition = "false";
                        step.addReviewNote("choice condition " + branch.expression + " is not translated.");
                    }
                    translateProcessors(route.getChildren(), flow, branch.steps);
                    step.branches.add(branch);
                } else if ("otherwise".equals(route.getName())) {
                    step.otherwise = new ArrayList<>();
                    translateProcessors(route.getChildren(), flow, step.otherwise);
                } else {
                    flow.unsupportedElements.add(route.getName());
                }
            }
            return step;
        }

        private static Step httpRequestStep(Xml.Tag processor) {
            Step step = new Step();
            step.kind = StepKind.HTTP_REQUEST;
            step.requestConfigRef = getAttribute(processor, "config-ref").orElse(null);
            step.requestUrl = getAttribute(processor, "url").orElse(null);
            step.requestPath = getAttribute(processor, "path").orElse("");
            step.requestMethod = getAttribute(processor, "method").orElse("GET").trim().toUpperCase(Locale.ROOT);
            for (Xml.Tag child : processor.getChildren()) {
                step.requestChildren.add(child.getName());
            }
            if (!step.requestChildren.isEmpty()) {
                step.addReviewNote("http:request " + String.join(", ", step.requestChildren) + " not migrated.");
            }
            if (!HTTP_METHODS.contains(step.requestMethod)) {
                step.addReviewNote("http:request method " + step.requestMethod + " not migrated.");
                step.requestMethod = "GET";
            }
            return step;
        }

        private static Step setVariableStep(Xml.Tag processor) {
            Step step = new Step();
            step.kind = StepKind.SET_VARIABLE;
            step.variableName = getAttribute(processor, "variableName").orElse("variable");
            String value = getAttribute(processor, "value").orElse("").trim();
            if (value.startsWith("#[") && value.endsWith("]")) {
                String expression = value.substring(2, value.length() - 1).trim();
                Matcher stringLiteral = DW_STRING_LITERAL.matcher(expression);
                if ("payload".equals(expression)) {
                    step.variableIsFunction = true;
                    step.variableValueJava = "message -> message.getPayload()";
                } else if (stringLiteral.matches()) {
                    String literal = stringLiteral.group(1) != null ? stringLiteral.group(1) : stringLiteral.group(2);
                    step.variableValueJava = "\"" + escapeJava(unescapeJsonString(literal)) + "\"";
                } else {
                    step.variableValueJava = "\"" + escapeJava(value) + "\"";
                    step.addReviewNote("set-variable '" + step.variableName
                            + "' is a DataWeave expression, kept as literal text: " + value);
                }
            } else {
                step.variableValueJava = "\"" + escapeJava(value) + "\"";
            }
            return step;
        }

        private static Step payloadStep(String sourceElement) {
            Step step = new Step();
            step.kind = StepKind.PAYLOAD;
            step.sourceElement = sourceElement;
            return step;
        }
    }

    @Override
    public Collection<? extends SourceFile> generate(Accumulator acc, ExecutionContext ctx) {
        if (!acc.foundMuleConfig) {
            return List.of();
        }

        String basePackage = acc.basePackage != null ? acc.basePackage : DEFAULT_BASE_PACKAGE;
        String packagePath = basePackage.replace('.', '/');
        String classPrefix = toClassPrefix(acc.artifactId);
        String appClass = classPrefix + "Application";
        String configClass = classPrefix + "IntegrationConfig";
        String appJavaPath = "src/main/java/" + packagePath + "/" + appClass + ".java";
        String integrationConfigPath = "src/main/java/" + packagePath + "/" + configClass + ".java";

        prepare(acc);

        List<SourceFile> generated = new ArrayList<>();
        JavaParser javaParser = JavaParser.fromJavaVersion()
                .dependsOn(SPRING_INTEGRATION_STUBS)
                .logCompilationWarningsAndErrors(false)
                .build();

        if (!acc.existingPaths.contains(appJavaPath)) {
            String appSource = buildApplicationJava(basePackage, appClass);
            javaParser.parse(ctx, appSource)
                    .map(sf -> (SourceFile) sf.withSourcePath(Path.of(appJavaPath)))
                    .forEach(generated::add);
        }

        boolean anyFlow = !acc.flows.isEmpty() || !acc.unmigratedFlows.isEmpty();
        if (anyFlow && !acc.existingPaths.contains(integrationConfigPath)) {
            String configSource = buildIntegrationConfigJava(basePackage, configClass, acc.flows, acc.unmigratedFlows);
            javaParser.parse(ctx, configSource)
                    .map(sf -> (SourceFile) sf.withSourcePath(Path.of(integrationConfigPath)))
                    .forEach(generated::add);
        }

        if (acc.flows.stream().anyMatch(flow -> !flow.callable)
                && !acc.existingPaths.contains(APPLICATION_PROPERTIES_PATH)) {
            String propsContent = "server.port=" + resolvePort(acc) + "\n";
            PlainTextParser.builder().build()
                    .parse(ctx, propsContent)
                    .map(sf -> (SourceFile) sf.withSourcePath(Path.of(APPLICATION_PROPERTIES_PATH)))
                    .forEach(generated::add);
        }

        return generated;
    }

    @Override
    public TreeVisitor<?, ExecutionContext> getVisitor(Accumulator acc) {
        if (!Boolean.TRUE.equals(deleteMigratedMuleFiles) || !acc.foundMuleConfig) {
            return TreeVisitor.noop();
        }
        prepare(acc);
        if (!acc.everyFlowMigrated()) {
            return TreeVisitor.noop();
        }
        return new TreeVisitor<Tree, ExecutionContext>() {
            @Override
            public Tree visit(Tree tree, ExecutionContext ctx) {
                if (tree instanceof SourceFile sourceFile) {
                    String path = normalize(sourceFile.getSourcePath());
                    if (!isBuildOutput(path) && (isUnder(path, MULE_SOURCE_DIR) || isMuleArtifactDescriptor(path))) {
                        return null;
                    }
                }
                return tree;
            }
        };
    }

    private static String resolvePort(Accumulator acc) {
        String port = null;
        for (MuleFlow flow : acc.flows) {
            if (flow.configRef != null && acc.listenerPortsByConfig.containsKey(flow.configRef)) {
                port = acc.listenerPortsByConfig.get(flow.configRef);
                break;
            }
        }
        if (port == null) {
            port = acc.defaultPort != null ? acc.defaultPort : FALLBACK_PORT;
        }

        Matcher placeholder = PROPERTY_PLACEHOLDER.matcher(port);
        if (!placeholder.matches()) {
            return port;
        }
        String key = placeholder.group(1).trim();
        String value = lookupProperty(acc, key);
        if (value == null || value.isBlank()) {
            value = placeholder.group(2);
        }
        if (value == null || value.isBlank()) {
            value = FALLBACK_PORT;
        }
        // Keep the Mule property name so environment-specific overrides still work, with the Mule value as default.
        return "${" + key + ":" + value.trim() + "}";
    }

    private static String lookupProperty(Accumulator acc, String key) {
        for (String referenced : acc.configurationPropertyFiles) {
            if (referenced.contains("${")) {
                continue;
            }
            for (Map.Entry<String, Map<String, String>> file : acc.resourceProperties.entrySet()) {
                if (file.getKey().endsWith("/" + referenced) && file.getValue().containsKey(key)) {
                    return file.getValue().get(key);
                }
            }
        }
        for (Map<String, String> properties : acc.resourceProperties.values()) {
            if (properties.containsKey(key)) {
                return properties.get(key);
            }
        }
        return null;
    }

    static Map<String, String> parseProperties(String content) {
        Map<String, String> result = new LinkedHashMap<>();
        for (String line : content.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!")) {
                continue;
            }
            int sep = -1;
            for (int i = 0; i < trimmed.length(); i++) {
                char c = trimmed.charAt(i);
                if (c == '=' || c == ':') {
                    sep = i;
                    break;
                }
            }
            if (sep > 0) {
                result.putIfAbsent(trimmed.substring(0, sep).trim(), trimmed.substring(sep + 1).trim());
            }
        }
        return result;
    }

    /**
     * Flattens simple block-style YAML ({@code http:\n  port: "8081"}) into dotted keys. Anything more
     * elaborate (lists, anchors, multi-line scalars) is ignored, which only means the port falls back to a default.
     */
    static Map<String, String> parseSimpleYaml(String content) {
        Map<String, String> result = new LinkedHashMap<>();
        Deque<int[]> indents = new ArrayDeque<>();
        Deque<String> keys = new ArrayDeque<>();
        for (String line : content.split("\\R")) {
            String withoutComment = line.replaceAll("\\s+#.*$", "");
            if (withoutComment.isBlank() || withoutComment.trim().startsWith("#")
                    || withoutComment.trim().equals("---") || withoutComment.trim().startsWith("-")) {
                continue;
            }
            int indent = withoutComment.length() - withoutComment.stripLeading().length();
            String trimmed = withoutComment.trim();
            int colon = trimmed.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            while (!indents.isEmpty() && indents.peek()[0] >= indent) {
                indents.pop();
                keys.pop();
            }
            String key = unquote(trimmed.substring(0, colon).trim());
            String value = trimmed.substring(colon + 1).trim();
            if (value.isEmpty()) {
                indents.push(new int[]{indent});
                keys.push(key);
            } else {
                List<String> path = new ArrayList<>(keys);
                java.util.Collections.reverse(path);
                path.add(key);
                result.putIfAbsent(String.join(".", path), unquote(value));
            }
        }
        return result;
    }

    private static String unquote(String value) {
        if (value.length() >= 2
                && ((value.startsWith("\"") && value.endsWith("\"")) || (value.startsWith("'") && value.endsWith("'")))) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    private static String buildApplicationJava(String basePackage, String appClass) {
        return """
                package %1$s;

                import org.springframework.boot.SpringApplication;
                import org.springframework.boot.autoconfigure.SpringBootApplication;

                @SpringBootApplication
                public class %2$s {

                    public static void main(String[] args) {
                        SpringApplication.run(%2$s.class, args);
                    }
                }
                """.formatted(basePackage, appClass);
    }

    /**
     * Resolves what needs every Mule file to have been scanned: listener paths, bean names, flow-ref targets and
     * outbound request URLs. Runs once, before generation and before the delete decision.
     */
    private static void prepare(Accumulator acc) {
        if (acc.prepared) {
            return;
        }
        acc.prepared = true;
        Set<String> beanNames = new HashSet<>();
        Map<String, MuleFlow> callableByName = new LinkedHashMap<>();
        for (MuleFlow flow : acc.flows) {
            String base = toMethodName(flow.name);
            String unique = base;
            for (int i = 2; !beanNames.add(unique); i++) {
                unique = base + i;
            }
            flow.beanName = unique;
            if (flow.callable) {
                callableByName.putIfAbsent(flow.name, flow);
            } else {
                flow.fullPath = resolveListenerPath(acc, flow);
            }
        }
        for (MuleFlow flow : acc.flows) {
            prepareSteps(acc, flow, flow.steps, callableByName);
        }
    }

    private static void prepareSteps(Accumulator acc, MuleFlow flow, List<Step> steps,
                                     Map<String, MuleFlow> callableByName) {
        for (Step step : steps) {
            if (step.kind == StepKind.FLOW_REF) {
                MuleFlow target = callableByName.get(step.flowRefTarget);
                if (target == null) {
                    flow.unsupportedElements.add("flow-ref to '" + step.flowRefTarget + "'");
                } else {
                    step.flowRefTarget = target.beanName;
                }
            } else if (step.kind == StepKind.HTTP_REQUEST) {
                resolveRequestUrl(acc, step);
            }
            for (List<Step> nested : step.nestedStepLists()) {
                prepareSteps(acc, flow, nested, callableByName);
            }
        }
    }

    private static void resolveRequestUrl(Accumulator acc, Step step) {
        String url;
        if (step.requestUrl != null && !step.requestUrl.isBlank()) {
            url = step.requestUrl.trim();
        } else {
            RequestConfig config = step.requestConfigRef != null ? acc.requestConfigs.get(step.requestConfigRef) : null;
            if (config == null) {
                step.addReviewNote("http:request config '" + step.requestConfigRef + "' was not found.");
                config = new RequestConfig("HTTP", "localhost", null, null);
            }
            String protocol = config.protocol() == null ? "http" : config.protocol().trim().toLowerCase(Locale.ROOT);
            String host = config.host() == null ? "localhost" : config.host().trim();
            String port = config.port() == null ? "" : config.port().trim();
            boolean defaultPort = port.isEmpty() || ("http".equals(protocol) && "80".equals(port))
                    || ("https".equals(protocol) && "443".equals(port));
            String base = joinPaths(config.basePath(), step.requestPath);
            url = protocol + "://" + host + (defaultPort ? "" : ":" + port) + ("/".equals(base) ? "" : base);
        }
        if (url.contains("#[")) {
            step.addReviewNote("http:request URL contains a DataWeave expression: " + url);
        }
        Matcher placeholders = Pattern.compile("\\$\\{([^}:]+)(?::([^}]*))?}").matcher(url);
        StringBuilder resolved = new StringBuilder();
        boolean usedProperties = false;
        while (placeholders.find()) {
            String value = lookupProperty(acc, placeholders.group(1).trim());
            if (value == null) {
                value = placeholders.group(2);
            }
            if (value == null) {
                value = placeholders.group();
                step.addReviewNote("http:request property " + placeholders.group() + " was not found.");
            }
            usedProperties = true;
            placeholders.appendReplacement(resolved, Matcher.quoteReplacement(value));
        }
        placeholders.appendTail(resolved);
        if (usedProperties) {
            step.addReviewNote("http:request URL was built from Mule properties; move environment-specific values "
                    + "to application.properties.");
        }
        step.requestUrl = resolved.toString();
    }

    private static boolean isSourceElement(String tagName) {
        return "scheduler".equals(tagName) || "poll".equals(tagName) || tagName.contains("listener")
                || tagName.contains(":on-") || tagName.endsWith("inbound-endpoint");
    }

    private static String buildIntegrationConfigJava(String basePackage, String configClass, List<MuleFlow> flows,
                                                     List<String> unmigratedFlows) {
        StringBuilder body = new StringBuilder();
        if (!unmigratedFlows.isEmpty()) {
            body.append("// TODO: Manual review required - these Mule flows start from a source this recipe does not\n");
            body.append("// migrate (only HTTP listeners are supported). They are still in src/main/mule:\n");
            for (String name : unmigratedFlows) {
                body.append("// - ").append(commentSafe(name)).append("\n");
            }
        }
        body.append("@Configuration\n");
        body.append("public class ").append(configClass).append(" {\n");

        for (MuleFlow flow : flows) {
            body.append("\n");
            body.append("    @Bean\n");
            body.append("    public IntegrationFlow ").append(flow.beanName).append("() {\n");
            if (flow.callable) {
                String chain = renderFlowBody(flow, true);
                body.append("        return flow -> flow\n");
                body.append(chain, 0, chain.length() - 1).append(";\n");
            } else {
                body.append("        return IntegrationFlow\n");
                body.append("                .from(Http.inboundGateway(\"").append(escapeJava(flow.fullPath)).append("\")\n");
                body.append("                        .requestMapping(mapping -> mapping.methods(")
                        .append(buildHttpMethodArgs(flow.allowedMethods))
                        .append(")))\n");
                body.append(renderFlowBody(flow, false));
                body.append("                .get();\n");
            }
            body.append("    }\n");
        }
        body.append("}\n");

        String code = body.toString();
        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(basePackage).append(";\n\n");
        if (code.contains("@Bean")) {
            sb.append("import org.springframework.context.annotation.Bean;\n");
        }
        sb.append("import org.springframework.context.annotation.Configuration;\n");
        if (code.contains("HttpMethod.")) {
            sb.append("import org.springframework.http.HttpMethod;\n");
        }
        if (code.contains("IntegrationFlow")) {
            sb.append("import org.springframework.integration.dsl.IntegrationFlow;\n");
        }
        if (code.contains("LoggingHandler.")) {
            sb.append("import org.springframework.integration.handler.LoggingHandler;\n");
        }
        if (code.contains("Http.")) {
            sb.append("import org.springframework.integration.http.dsl.Http;\n");
        }
        if (code.contains("Message.class")) {
            sb.append("import org.springframework.messaging.Message;\n");
        }
        sb.append("\n");
        boolean linkedHashMap = code.contains("new LinkedHashMap<>()");
        if (linkedHashMap || code.contains("Map.of(") || code.contains("Map<String, Object>")) {
            if (linkedHashMap) {
                sb.append("import java.util.LinkedHashMap;\n");
            }
            sb.append("import java.util.Map;\n\n");
        }
        return sb.append(code).toString();
    }

    /**
     * Renders the processor chain of a flow, one call per line, each line starting with the chain indentation.
     * Every flow ends with an element that replies, so the calling gateway or HTTP client gets a response.
     */
    private static String renderFlowBody(MuleFlow flow, boolean callable) {
        StringBuilder sb = new StringBuilder();
        if (!flow.unsupportedElements.isEmpty()) {
            appendUnsupportedFlow(sb, flow);
            return sb.toString();
        }
        renderSteps(sb, flow, flow.steps, 0);
        Step last = flow.steps.isEmpty() ? null : flow.steps.get(flow.steps.size() - 1);
        if (last == null || last.kind == StepKind.LOG) {
            // log() at the end of a flow is one-way, so add an element that replies. An HTTP flow that never sets
            // the payload answers with an empty JSON object; otherwise bridge() replies with the current payload.
            boolean onlyLogs = flow.steps.stream().allMatch(step -> step.kind == StepKind.LOG);
            sb.append(!callable && onlyLogs
                    ? "                .handle((payload, headers) -> Map.of())\n"
                    : "                .bridge()\n");
        }
        return sb.toString();
    }

    /**
     * The flow-ref, http:request, set-variable and foreach translations follow the approach of the FlowRef, HttpRequest,
     * SetProperty and Foreach translators in Spring Boot Migrator
     * (https://github.com/spring-projects-experimental/spring-boot-migrator, Apache-2.0), rewritten for Mule 4.
     */
    private static void renderSteps(StringBuilder sb, MuleFlow flow, List<Step> steps, int depth) {
        for (Step step : steps) {
            if (step.reviewNote != null) {
                sb.append("                // TODO: Manual review required - ").append(commentSafe(step.reviewNote))
                        .append("\n");
            }
            switch (step.kind) {
                case LOG -> {
                    if (step.loggerNeedsReview) {
                        sb.append("                // TODO: Manual review required - logger expression kept as literal text: ")
                                .append(commentSafe(step.loggerMessage))
                                .append("\n");
                    }
                    sb.append("                .log(LoggingHandler.Level.")
                            .append(toLoggingHandlerLevel(step.loggerLevel))
                            .append(", message -> ")
                            .append(step.loggerJavaExpression)
                            .append(")\n");
                }
                case PAYLOAD -> appendPayloadStep(sb, flow, step);
                case FLOW_REF -> sb.append("                .gateway(\"").append(escapeJava(step.flowRefTarget))
                        .append(".input\")\n");
                case HTTP_REQUEST -> {
                    // Inbound HTTP headers travel with the message; drop accept-encoding so the response is not
                    // returned compressed.
                    sb.append("                .headerFilter(\"accept-encoding\")\n");
                    sb.append("                .handle(Http.outboundGateway(\"").append(escapeJava(step.requestUrl))
                            .append("\")\n");
                    sb.append("                        .httpMethod(HttpMethod.").append(step.requestMethod).append(")\n");
                    sb.append("                        .expectedResponseType(String.class))\n");
                }
                case SET_VARIABLE -> sb.append("                .enrichHeaders(h -> h.")
                        .append(step.variableIsFunction ? "headerFunction" : "header")
                        .append("(\"").append(escapeJava(step.variableName)).append("\", ")
                        .append(step.variableValueJava)
                        .append(", true))\n");
                case FOREACH -> {
                    sb.append("                .split()\n");
                    renderSteps(sb, flow, step.children, depth);
                    sb.append("                .aggregate()\n");
                }
                case CHOICE -> renderChoice(sb, flow, step, depth);
            }
        }
    }

    private static final Pattern CONDITION_OPERAND = Pattern.compile("payload|vars\\.([A-Za-z_][A-Za-z0-9_]*)");

    /**
     * Translates a simple Mule 4 {@code when} expression into a Java condition over the Spring Integration
     * {@code message}: {@code payload} or {@code vars.name} compared with {@code ==} or {@code !=} to a string
     * literal, or {@code true}/{@code false}. Returns {@code null} for anything else.
     */
    static String translateCondition(String expression) {
        String body = expression.trim();
        if (body.startsWith("#[") && body.endsWith("]")) {
            body = body.substring(2, body.length() - 1).trim();
        }
        if ("true".equals(body) || "false".equals(body)) {
            return body;
        }
        Matcher comparison = Pattern.compile("^(.+?)\\s*(==|!=)\\s*(.+)$").matcher(body);
        if (!comparison.matches()) {
            return null;
        }
        String left = comparison.group(1).trim();
        String right = comparison.group(3).trim();
        String operand;
        String literal;
        if (CONDITION_OPERAND.matcher(left).matches() && DW_STRING_LITERAL.matcher(right).matches()) {
            operand = left;
            literal = right;
        } else if (CONDITION_OPERAND.matcher(right).matches() && DW_STRING_LITERAL.matcher(left).matches()) {
            operand = right;
            literal = left;
        } else {
            return null;
        }
        Matcher literalMatcher = DW_STRING_LITERAL.matcher(literal);
        literalMatcher.matches();
        String text = literalMatcher.group(1) != null ? literalMatcher.group(1) : literalMatcher.group(2);
        Matcher operandMatcher = CONDITION_OPERAND.matcher(operand);
        operandMatcher.matches();
        // set-variable becomes a message header, so vars.name reads the header of the same name.
        String javaOperand = operandMatcher.group(1) == null
                ? "message.getPayload()"
                : "message.getHeaders().get(\"" + escapeJava(operandMatcher.group(1)) + "\")";
        String equals = "\"" + escapeJava(unescapeJsonString(text)) + "\".equals(" + javaOperand + ")";
        return "==".equals(comparison.group(2)) ? equals : "!" + equals;
    }

    /**
     * Renders a Mule {@code choice} as a router whose function returns the key of the first matching
     * {@code when}, which keeps Mule's first-match semantics. Without {@code otherwise}, the message continues
     * unchanged, as it does in Mule. Ported from the ChoiceTranslator in Spring Boot Migrator, which renders
     * the same route and subFlowMapping structure with a TODO for every condition.
     */
    private static void renderChoice(StringBuilder sb, MuleFlow flow, Step step, int depth) {
        // Nested routers need their own lambda parameter names, or javac reports a redeclared variable.
        String mapping = depth == 0 ? "mapping" : "mapping" + depth;
        StringBuilder key = new StringBuilder();
        for (int i = 0; i < step.branches.size(); i++) {
            key.append(step.branches.get(i).condition).append(" ? \"when-").append(i + 1).append("\" : ");
        }
        key.append("\"otherwise\"");
        sb.append("                .route(Message.class, message -> ").append(key).append(",\n");
        sb.append("                        ").append(mapping).append(" -> ").append(mapping).append("\n");
        sb.append("                                .resolutionRequired(false)");
        for (int i = 0; i < step.branches.size(); i++) {
            sb.append("\n                                .subFlowMapping(\"when-").append(i + 1).append("\", ")
                    .append(renderBranch(flow, step.branches.get(i).steps, depth));
        }
        if (step.otherwise != null) {
            sb.append("\n                                .defaultSubFlowMapping(").append(renderBranch(flow, step.otherwise, depth));
        } else {
            sb.append("\n                                .defaultOutputToParentFlow()");
        }
        sb.append(")\n");
    }

    /** Renders one choice branch as a sub-flow lambda, ending with an element that returns to the main flow. */
    private static String renderBranch(MuleFlow flow, List<Step> steps, int depth) {
        String sf = depth == 0 ? "sf" : "sf" + depth;
        StringBuilder chain = new StringBuilder();
        renderSteps(chain, flow, steps, depth + 1);
        if (steps.isEmpty() || steps.get(steps.size() - 1).kind == StepKind.LOG) {
            chain.append("                .bridge()\n");
        }
        StringBuilder branch = new StringBuilder(sf + " -> " + sf);
        for (String line : chain.toString().split("\n")) {
            branch.append("\n                        ").append(line);
        }
        return branch.append(")").toString();
    }

    private static void appendUnsupportedFlow(StringBuilder sb, MuleFlow flow) {
        List<String> distinct = flow.unsupportedElements.stream().distinct().toList();
        sb.append("                .handle((payload, headers) -> {\n");
        sb.append("                    // TODO: Manual review required - Mule flow '")
                .append(commentSafe(flow.name))
                .append("' uses elements this recipe does not migrate: ")
                .append(commentSafe(String.join(", ", distinct)))
                .append(".\n");
        sb.append("                    // The original flow is still in src/main/mule.\n");
        sb.append("                    throw new UnsupportedOperationException(\"Mule flow '")
                .append(escapeJava(flow.name))
                .append("' has not been migrated yet\");\n");
        sb.append("                })\n");
    }

    private static void appendPayloadStep(StringBuilder sb, MuleFlow flow, Step step) {
        if (step.complexDataWeave) {
            sb.append("                .handle((payload, headers) -> {\n");
            sb.append("                    // TODO: Manual review required - <").append(step.sourceElement)
                    .append("> in Mule flow '")
                    .append(commentSafe(flow.name))
                    .append("' contains complex DataWeave expression.\n");
            if (step.rawDataWeave != null && !step.rawDataWeave.isBlank()) {
                for (String line : step.rawDataWeave.trim().split("\\R")) {
                    sb.append("                    // DataWeave: ").append(commentSafe(line.trim())).append("\n");
                }
            }
            sb.append("                    return Map.of(\"status\", \"TODO: migrate DataWeave transform\");\n");
            sb.append("                })\n");
        } else if (step.literalPayload != null) {
            sb.append("                .handle((payload, headers) -> \"")
                    .append(escapeJava(step.literalPayload))
                    .append("\")\n");
        } else if (step.staticJsonPayload.isEmpty()) {
            sb.append("                .handle((payload, headers) -> Map.of())\n");
        } else if (step.staticJsonPayload.size() <= 10) {
            sb.append("                .handle((payload, headers) -> Map.of(");
            boolean first = true;
            for (Map.Entry<String, String> entry : step.staticJsonPayload.entrySet()) {
                if (!first) {
                    sb.append(", ");
                }
                sb.append("\"").append(escapeJava(entry.getKey())).append("\", ")
                        .append("\"").append(escapeJava(entry.getValue())).append("\"");
                first = false;
            }
            sb.append("))\n");
        } else {
            sb.append("                .handle((payload, headers) -> {\n");
            sb.append("                    Map<String, Object> response = new LinkedHashMap<>();\n");
            for (Map.Entry<String, String> entry : step.staticJsonPayload.entrySet()) {
                sb.append("                    response.put(\"")
                        .append(escapeJava(entry.getKey())).append("\", \"")
                        .append(escapeJava(entry.getValue())).append("\");\n");
            }
            sb.append("                    return response;\n");
            sb.append("                })\n");
        }
    }

    /**
     * Builds the class-name prefix from the Maven artifactId, so {@code calculator-api} becomes
     * {@code CalculatorApiApplication}. Without a pom the classes are simply {@code Application} and
     * {@code IntegrationConfig}.
     */
    static String toClassPrefix(String artifactId) {
        if (artifactId == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String part : artifactId.split("[^A-Za-z0-9]+")) {
            if (!part.isEmpty()) {
                sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
            }
        }
        if (sb.length() > 0 && !Character.isJavaIdentifierStart(sb.charAt(0))) {
            sb.insert(0, "App");
        }
        return sb.toString();
    }

    /**
     * Prefixes the listener path with the {@code basePath} of its {@code http:listener-config}. A basePath given
     * as a property placeholder is resolved from the project's property files when possible.
     */
    private static String resolveListenerPath(Accumulator acc, MuleFlow flow) {
        String basePath = flow.configRef != null ? acc.basePathsByConfig.get(flow.configRef) : null;
        if (basePath == null && acc.basePathsByConfig.size() == 1 && flow.configRef == null) {
            basePath = acc.basePathsByConfig.values().iterator().next();
        }
        if (basePath != null) {
            Matcher placeholder = PROPERTY_PLACEHOLDER.matcher(basePath);
            if (placeholder.matches()) {
                String value = lookupProperty(acc, placeholder.group(1).trim());
                basePath = value != null ? value : placeholder.group(2);
            }
        }
        return joinPaths(basePath, flow.path);
    }

    static String joinPaths(String basePath, String path) {
        String base = basePath == null ? "" : basePath.trim();
        if (base.endsWith("/*")) {
            base = base.substring(0, base.length() - 2);
        }
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        if (!base.isEmpty() && !base.startsWith("/")) {
            base = "/" + base;
        }
        String rest = path == null ? "" : path.trim();
        if (!rest.startsWith("/")) {
            rest = "/" + rest;
        }
        return base + rest;
    }

    /**
     * Turns a Mule logger message into a Java expression over the Spring Integration {@code message}. Literal text
     * stays a string, {@code #[payload]} becomes {@code message.getPayload()}, and any other DataWeave expression is
     * kept as literal text and flagged for review.
     */
    static void translateLoggerMessage(Step step) {
        String text = step.loggerMessage;
        List<String> parts = new ArrayList<>();
        StringBuilder literal = new StringBuilder();
        int i = 0;
        while (i < text.length()) {
            int start = text.indexOf("#[", i);
            if (start < 0) {
                literal.append(text.substring(i));
                break;
            }
            int end = findClosingBracket(text, start + 2);
            if (end < 0) {
                literal.append(text.substring(i));
                break;
            }
            literal.append(text, i, start);
            String expression = text.substring(start + 2, end).trim();
            if ("payload".equals(expression)) {
                if (literal.length() > 0) {
                    parts.add("\"" + escapeJava(literal.toString()) + "\"");
                    literal.setLength(0);
                }
                parts.add("message.getPayload()");
            } else {
                literal.append(text, start, end + 1);
                step.loggerNeedsReview = true;
            }
            i = end + 1;
        }
        if (literal.length() > 0 || parts.isEmpty()) {
            parts.add("\"" + escapeJava(literal.toString()) + "\"");
        }
        // String concatenation needs a String operand first; a lone payload is returned as-is.
        if (parts.size() > 1 && !parts.get(0).startsWith("\"")) {
            parts.add(0, "\"\"");
        }
        step.loggerJavaExpression = String.join(" + ", parts);
    }

    private static int findClosingBracket(String text, int from) {
        int depth = 1;
        for (int i = from; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '[') {
                depth++;
            } else if (c == ']' && --depth == 0) {
                return i;
            }
        }
        return -1;
    }

    private static String buildHttpMethodArgs(String allowedMethods) {
        if (allowedMethods == null || allowedMethods.isBlank()) {
            // A Mule listener without allowedMethods accepts every method.
            return ALL_HTTP_METHODS;
        }
        String[] parts = allowedMethods.split(",");
        List<String> methods = new ArrayList<>();
        for (String part : parts) {
            String upper = part.trim().toUpperCase(Locale.ROOT);
            switch (upper) {
                case "GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "TRACE" ->
                        methods.add("HttpMethod." + upper);
                default -> {
                    // ignore unknown token
                }
            }
        }
        return methods.isEmpty() ? "HttpMethod.GET" : String.join(", ", methods);
    }

    private static String toLoggingHandlerLevel(String level) {
        if (level == null) {
            return "INFO";
        }
        return switch (level.trim().toUpperCase(Locale.ROOT)) {
            case "TRACE" -> "TRACE";
            case "DEBUG" -> "DEBUG";
            case "WARN", "WARNING" -> "WARN";
            case "ERROR" -> "ERROR";
            case "FATAL" -> "FATAL";
            default -> "INFO";
        };
    }

    private static String toMethodName(String flowName) {
        if (flowName == null || flowName.isBlank()) {
            return "integrationFlow";
        }
        String[] parts = flowName.split("[^A-Za-z0-9]+");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            if (sb.isEmpty()) {
                sb.append(part.substring(0, 1).toLowerCase(Locale.ROOT)).append(part.substring(1));
            } else {
                sb.append(part.substring(0, 1).toUpperCase(Locale.ROOT)).append(part.substring(1));
            }
        }
        if (sb.isEmpty() || !Character.isJavaIdentifierStart(sb.charAt(0))) {
            return "integrationFlow";
        }
        return sb.toString();
    }

    /**
     * A {@code set-payload} value is a literal unless it is wrapped in {@code #[...]}, in which case it is DataWeave.
     */
    static void analyzeSetPayloadValue(String value, Step step) {
        String trimmed = value.trim();
        if (trimmed.startsWith("#[") && trimmed.endsWith("]")) {
            String expression = trimmed.substring(2, trimmed.length() - 1).trim();
            step.rawDataWeave = expression;
            analyzeDataWeave(expression, step);
            return;
        }
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            Optional<Map<String, String>> parsed = parseFlatJsonObject(trimmed);
            if (parsed.isPresent()) {
                step.staticJsonPayload.putAll(parsed.get());
                return;
            }
        }
        step.literalPayload = value;
    }

    static void analyzeDataWeave(String rawDataWeave, Step step) {
        if (rawDataWeave == null || rawDataWeave.isBlank()) {
            return;
        }
        String body = rawDataWeave.trim();
        int sepIdx = body.indexOf("---");
        if (sepIdx >= 0) {
            String header = body.substring(0, sepIdx);
            if (header.contains("fun ") || header.contains("var ") || header.contains("import ")) {
                step.complexDataWeave = true;
                return;
            }
            body = body.substring(sepIdx + 3).trim();
        }

        Matcher stringLiteral = DW_STRING_LITERAL.matcher(body);
        if (stringLiteral.matches()) {
            String literal = stringLiteral.group(1) != null ? stringLiteral.group(1) : stringLiteral.group(2);
            step.literalPayload = unescapeJsonString(literal);
            return;
        }

        if (COMPLEX_DW_KEYWORDS.matcher(body).find()
                || body.contains("++")
                || body.contains("->")
                || body.contains("$")
                || !body.startsWith("{")
                || !body.endsWith("}")) {
            step.complexDataWeave = true;
            return;
        }

        Optional<Map<String, String>> parsed = parseFlatJsonObject(body);
        if (parsed.isPresent()) {
            step.staticJsonPayload.putAll(parsed.get());
        } else {
            step.complexDataWeave = true;
        }
    }

    /**
     * Parses an object whose values are all string literals, such as {@code {"message": "Hello"}}. Returns empty
     * for anything else (nested values, numbers, expressions), and an empty map for {@code {}}.
     */
    private static Optional<Map<String, String>> parseFlatJsonObject(String body) {
        String inner = body.substring(1, body.length() - 1).trim();
        if (inner.isEmpty()) {
            return Optional.of(Map.of());
        }
        if (inner.contains("{") || inner.contains("}") || inner.contains("[") || inner.contains("]")) {
            return Optional.empty();
        }
        Map<String, String> parsed = new LinkedHashMap<>();
        for (String entry : splitTopLevelEntries(inner)) {
            String trimmed = entry.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            Matcher matcher = SIMPLE_KV_PATTERN.matcher(trimmed);
            if (!matcher.matches()) {
                return Optional.empty();
            }
            String key = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
            parsed.put(key, unescapeJsonString(matcher.group(3)));
        }
        return parsed.isEmpty() ? Optional.empty() : Optional.of(parsed);
    }

    private static List<String> splitTopLevelEntries(String input) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        boolean escaped = false;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (escaped) {
                current.append(c);
                escaped = false;
            } else if (c == '\\') {
                current.append(c);
                escaped = true;
            } else if (c == '"') {
                current.append(c);
                inQuotes = !inQuotes;
            } else if (c == ',' && !inQuotes) {
                result.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        if (!current.isEmpty()) {
            result.add(current.toString());
        }
        return result;
    }

    private static Optional<String> getAttribute(Xml.Tag tag, String attributeName) {
        return tag.getAttributes().stream()
                .filter(attr -> attributeName.equals(attr.getKeyAsString()))
                .map(Xml.Attribute::getValueAsString)
                .map(MigrateMuleToSpringBoot::decodeXmlEntities)
                .findFirst();
    }

    private static final Pattern XML_ENTITY = Pattern.compile("&(#x[0-9A-Fa-f]+|#[0-9]+|lt|gt|amp|quot|apos);");

    /** OpenRewrite keeps attribute values as written, so decode entities such as {@code &gt;} and {@code &#10;}. */
    static String decodeXmlEntities(String value) {
        if (value.indexOf('&') < 0) {
            return value;
        }
        Matcher entity = XML_ENTITY.matcher(value);
        StringBuilder decoded = new StringBuilder();
        while (entity.find()) {
            String name = entity.group(1);
            String replacement = switch (name) {
                case "lt" -> "<";
                case "gt" -> ">";
                case "amp" -> "&";
                case "quot" -> "\"";
                case "apos" -> "'";
                default -> new String(Character.toChars(name.startsWith("#x")
                        ? Integer.parseInt(name.substring(2), 16)
                        : Integer.parseInt(name.substring(1))));
            };
            entity.appendReplacement(decoded, Matcher.quoteReplacement(replacement));
        }
        entity.appendTail(decoded);
        return decoded.toString();
    }

    private static Optional<Xml.Tag> findChildTag(Xml.Tag parent, String name) {
        return parent.getChildren().stream()
                .filter(child -> name.equals(child.getName()))
                .findFirst();
    }

    private static Optional<Xml.Tag> findDescendantTag(Xml.Tag parent, String name) {
        for (Xml.Tag child : parent.getChildren()) {
            if (name.equals(child.getName())) {
                return Optional.of(child);
            }
            Optional<Xml.Tag> nested = findDescendantTag(child, name);
            if (nested.isPresent()) {
                return nested;
            }
        }
        return Optional.empty();
    }

    private static String extractTextContent(Xml.Tag tag) {
        if (tag.getContent() == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Content content : tag.getContent()) {
            if (content instanceof Xml.CharData charData) {
                sb.append(charData.getText());
            }
        }
        return sb.toString().trim();
    }

    private static String unescapeJsonString(String value) {
        return value.replace("\\\"", "\"").replace("\\'", "'").replace("\\\\", "\\");
    }

    private static String escapeJava(String value) {
        return value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
    }

    /**
     * Makes text safe inside a Java line comment. Java translates unicode escapes (a backslash followed by "u")
     * even in comments, so an APIkit flow name that contains a backslash could otherwise break compilation.
     */
    private static String commentSafe(String value) {
        return value.replace("\\", "\\\\").replace("\r", " ").replace("\n", " ");
    }
}
