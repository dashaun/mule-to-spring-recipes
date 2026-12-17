package dev.dashaun.rewrite;

import org.openrewrite.ExecutionContext;
import org.openrewrite.ScanningRecipe;
import org.openrewrite.SourceFile;
import org.openrewrite.TreeVisitor;
import org.openrewrite.java.JavaParser;
import org.openrewrite.text.PlainTextParser;
import org.openrewrite.xml.XmlIsoVisitor;
import org.openrewrite.xml.tree.Content;
import org.openrewrite.xml.tree.Xml;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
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
            public final class IntegrationFlowBuilder {
                public <P> IntegrationFlowBuilder log(LoggingHandler.Level level, Function<Message<P>, Object> function) {
                    return this;
                }
                public <P> IntegrationFlowBuilder handle(GenericHandler<P> handler) {
                    return this;
                }
                public IntegrationFlow get() {
                    return null;
                }
            }
            """,
            """
            package org.springframework.integration.dsl;
            public interface IntegrationFlow {
                static IntegrationFlowBuilder from(MessagingGatewaySpec<?, ?> gatewaySpec) {
                    return new IntegrationFlowBuilder();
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
            }
            """
    };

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
        final List<MuleFlow> flows = new ArrayList<>();
    }

    static class MuleFlow {
        String name;
        String configRef;
        String path;
        String allowedMethods;
        String loggerLevel;
        String loggerMessage;
        String rawDataWeave;
        Map<String, String> staticJsonPayload = new LinkedHashMap<>();
        boolean complexDataWeave;
    }

    @Override
    public Accumulator getInitialValue(ExecutionContext ctx) {
        return new Accumulator();
    }

    @Override
    public TreeVisitor<?, ExecutionContext> getScanner(Accumulator acc) {
        return new TreeVisitor<SourceFile, ExecutionContext>() {
            @Override
            public SourceFile visit(org.openrewrite.Tree tree, ExecutionContext ctx) {
                if (!(tree instanceof SourceFile sourceFile)) {
                    return (SourceFile) tree;
                }
                String normalizedPath = sourceFile.getSourcePath().toString().replace('\\', '/');
                acc.existingPaths.add(normalizedPath);

                if (sourceFile instanceof Xml.Document doc) {
                    if ("pom.xml".equals(normalizedPath) && acc.basePackage == null) {
                        doc.getRoot().getChildValue("groupId")
                                .map(String::trim)
                                .filter(g -> !g.isEmpty())
                                .ifPresent(groupId -> acc.basePackage = sanitizePackage(groupId) + ".spring");
                    } else if (isMuleDocument(doc, normalizedPath)) {
                        acc.foundMuleConfig = true;
                        new MuleXmlScanner(acc).visit(doc, ctx);
                    }
                }
                return sourceFile;
            }
        };
    }

    private static boolean isMuleDocument(Xml.Document doc, String normalizedPath) {
        if ("mule".equals(doc.getRoot().getName())) {
            return true;
        }
        return normalizedPath.startsWith("src/main/mule/") && normalizedPath.endsWith(".xml");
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
            if ("http:listener-config".equals(tagName)) {
                String configName = getAttribute(tag, "name").orElse("default");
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
            } else if ("flow".equals(tagName)) {
                MuleFlow flow = new MuleFlow();
                flow.name = getAttribute(tag, "name").orElse("hello-flow");

                findDescendantTag(tag, "http:listener").ifPresent(listener -> {
                    flow.configRef = getAttribute(listener, "config-ref").orElse(null);
                    flow.path = getAttribute(listener, "path").orElse("/hello");
                    flow.allowedMethods = getAttribute(listener, "allowedMethods").orElse("GET");
                });

                findDescendantTag(tag, "logger").ifPresent(logger -> {
                    flow.loggerLevel = getAttribute(logger, "level").orElse("INFO");
                    flow.loggerMessage = getAttribute(logger, "message").orElse(null);
                });

                Optional<Xml.Tag> eeTransform = findDescendantTag(tag, "ee:transform");
                if (eeTransform.isPresent()) {
                    Xml.Tag transform = eeTransform.get();
                    Optional<Xml.Tag> setPayload = findDescendantTag(transform, "ee:set-payload");
                    String dw = setPayload.map(MigrateMuleToSpringBoot::extractTextContent)
                            .orElseGet(() -> extractTextContent(transform));
                    flow.rawDataWeave = dw;
                    analyzeDataWeave(dw, flow);
                } else {
                    findDescendantTag(tag, "set-payload").ifPresent(setPayload -> {
                        String rawValue = getAttribute(setPayload, "value").orElse("").trim();
                        if (rawValue.startsWith("#[") && rawValue.endsWith("]")) {
                            rawValue = rawValue.substring(2, rawValue.length() - 1).trim();
                        }
                        flow.rawDataWeave = rawValue;
                        analyzeDataWeave(rawValue, flow);
                    });
                }

                if (flow.path != null) {
                    acc.flows.add(flow);
                }
            }
            return super.visitTag(tag, ctx);
        }
    }

    @Override
    public Collection<? extends SourceFile> generate(Accumulator acc, ExecutionContext ctx) {
        if (!acc.foundMuleConfig || acc.flows.isEmpty()) {
            return Collections.emptyList();
        }

        String basePackage = acc.basePackage != null ? acc.basePackage : DEFAULT_BASE_PACKAGE;
        String packagePath = basePackage.replace('.', '/');
        String appJavaPath = "src/main/java/" + packagePath + "/HelloApplication.java";
        String integrationConfigPath = "src/main/java/" + packagePath + "/HelloIntegrationConfig.java";

        List<SourceFile> generated = new ArrayList<>();
        JavaParser javaParser = JavaParser.fromJavaVersion()
                .dependsOn(SPRING_INTEGRATION_STUBS)
                .logCompilationWarningsAndErrors(false)
                .build();

        if (!acc.existingPaths.contains(appJavaPath)) {
            String appSource = buildApplicationJava(basePackage);
            javaParser.parse(ctx, appSource)
                    .map(sf -> (SourceFile) sf.withSourcePath(Path.of(appJavaPath)))
                    .forEach(generated::add);
        }

        if (!acc.existingPaths.contains(integrationConfigPath)) {
            String configSource = buildIntegrationConfigJava(basePackage, acc.flows);
            javaParser.parse(ctx, configSource)
                    .map(sf -> (SourceFile) sf.withSourcePath(Path.of(integrationConfigPath)))
                    .forEach(generated::add);
        }

        if (!acc.existingPaths.contains(APPLICATION_PROPERTIES_PATH)) {
            String port = resolvePort(acc);
            String propsContent = "server.port=" + port + "\n";
            PlainTextParser.builder().build()
                    .parse(ctx, propsContent)
                    .map(sf -> (SourceFile) sf.withSourcePath(Path.of(APPLICATION_PROPERTIES_PATH)))
                    .forEach(generated::add);
        }

        return generated;
    }

    @Override
    public TreeVisitor<?, ExecutionContext> getVisitor(Accumulator acc) {
        return TreeVisitor.noop();
    }

    private static String resolvePort(Accumulator acc) {
        for (MuleFlow flow : acc.flows) {
            if (flow.configRef != null && acc.listenerPortsByConfig.containsKey(flow.configRef)) {
                return acc.listenerPortsByConfig.get(flow.configRef);
            }
        }
        return acc.defaultPort != null ? acc.defaultPort : "8081";
    }

    private static String buildApplicationJava(String basePackage) {
        return """
                package %s;

                import org.springframework.boot.SpringApplication;
                import org.springframework.boot.autoconfigure.SpringBootApplication;

                @SpringBootApplication
                public class HelloApplication {

                    public static void main(String[] args) {
                        SpringApplication.run(HelloApplication.class, args);
                    }
                }
                """.formatted(basePackage);
    }

    private static String buildIntegrationConfigJava(String basePackage, List<MuleFlow> flows) {
        boolean needsLoggingHandler = false;
        boolean needsLinkedHashMap = false;

        for (MuleFlow flow : flows) {
            if (flow.loggerMessage != null && !flow.loggerMessage.isBlank()) {
                needsLoggingHandler = true;
            }
            if (!flow.complexDataWeave && flow.staticJsonPayload.size() > 10) {
                needsLinkedHashMap = true;
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append("package ").append(basePackage).append(";\n\n");
        sb.append("import org.springframework.context.annotation.Bean;\n");
        sb.append("import org.springframework.context.annotation.Configuration;\n");
        sb.append("import org.springframework.http.HttpMethod;\n");
        sb.append("import org.springframework.integration.dsl.IntegrationFlow;\n");
        if (needsLoggingHandler) {
            sb.append("import org.springframework.integration.handler.LoggingHandler;\n");
        }
        sb.append("import org.springframework.integration.http.dsl.Http;\n\n");
        if (needsLinkedHashMap) {
            sb.append("import java.util.LinkedHashMap;\n");
        }
        sb.append("import java.util.Map;\n\n");
        sb.append("@Configuration\n");
        sb.append("public class HelloIntegrationConfig {\n");

        for (MuleFlow flow : flows) {
            String path = flow.path != null ? flow.path : "/hello";
            sb.append("\n");
            sb.append("    @Bean\n");
            sb.append("    public IntegrationFlow ").append(toMethodName(flow.name)).append("() {\n");
            sb.append("        return IntegrationFlow\n");
            sb.append("                .from(Http.inboundGateway(\"").append(escapeJava(path)).append("\")\n");
            sb.append("                        .requestMapping(mapping -> mapping.methods(")
                    .append(buildHttpMethodArgs(flow.allowedMethods))
                    .append(")))\n");

            if (flow.loggerMessage != null && !flow.loggerMessage.isBlank()) {
                sb.append("                .log(LoggingHandler.Level.")
                        .append(toLoggingHandlerLevel(flow.loggerLevel))
                        .append(", message -> \"")
                        .append(escapeJava(flow.loggerMessage))
                        .append("\")\n");
            }

            if (flow.complexDataWeave) {
                sb.append("                .handle((payload, headers) -> {\n");
                sb.append("                    // TODO: Manual review required - <ee:transform> in Mule flow '")
                        .append(escapeJava(flow.name))
                        .append("' contains complex DataWeave expression.\n");
                if (flow.rawDataWeave != null && !flow.rawDataWeave.isBlank()) {
                    for (String line : flow.rawDataWeave.trim().split("\\R")) {
                        sb.append("                    // DataWeave: ").append(line.trim()).append("\n");
                    }
                }
                sb.append("                    return Map.of(\"status\", \"TODO: migrate DataWeave transform\");\n");
                sb.append("                })\n");
            } else if (!flow.staticJsonPayload.isEmpty()) {
                if (flow.staticJsonPayload.size() <= 10) {
                    sb.append("                .handle((payload, headers) -> Map.of(");
                    boolean first = true;
                    for (Map.Entry<String, String> entry : flow.staticJsonPayload.entrySet()) {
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
                    for (Map.Entry<String, String> entry : flow.staticJsonPayload.entrySet()) {
                        sb.append("                    response.put(\"")
                                .append(escapeJava(entry.getKey())).append("\", \"")
                                .append(escapeJava(entry.getValue())).append("\");\n");
                    }
                    sb.append("                    return response;\n");
                    sb.append("                })\n");
                }
            } else {
                sb.append("                .handle((payload, headers) -> Map.of())\n");
            }

            sb.append("                .get();\n");
            sb.append("    }\n");
        }

        sb.append("}\n");
        return sb.toString();
    }

    private static String buildHttpMethodArgs(String allowedMethods) {
        if (allowedMethods == null || allowedMethods.isBlank()) {
            return "HttpMethod.GET";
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

    private static void analyzeDataWeave(String rawDataWeave, MuleFlow flow) {
        if (rawDataWeave == null || rawDataWeave.isBlank()) {
            return;
        }
        String body = rawDataWeave.trim();
        int sepIdx = body.indexOf("---");
        if (sepIdx >= 0) {
            String header = body.substring(0, sepIdx);
            if (header.contains("fun ") || header.contains("var ") || header.contains("import ")) {
                flow.complexDataWeave = true;
                return;
            }
            body = body.substring(sepIdx + 3).trim();
        }

        if (COMPLEX_DW_KEYWORDS.matcher(body).find()
                || body.contains("++")
                || body.contains("->")
                || body.contains("$")) {
            flow.complexDataWeave = true;
            return;
        }

        if (!body.startsWith("{") || !body.endsWith("}")) {
            flow.complexDataWeave = true;
            return;
        }

        String inner = body.substring(1, body.length() - 1).trim();
        if (inner.isEmpty()) {
            return;
        }
        if (inner.contains("{") || inner.contains("}") || inner.contains("[") || inner.contains("]")) {
            flow.complexDataWeave = true;
            return;
        }

        List<String> entries = splitTopLevelEntries(inner);
        Map<String, String> parsed = new LinkedHashMap<>();
        for (String entry : entries) {
            String trimmed = entry.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            Matcher matcher = SIMPLE_KV_PATTERN.matcher(trimmed);
            if (!matcher.matches()) {
                flow.complexDataWeave = true;
                return;
            }
            String key = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
            String value = unescapeJsonString(matcher.group(3));
            parsed.put(key, value);
        }

        if (parsed.isEmpty()) {
            flow.complexDataWeave = true;
        } else {
            flow.staticJsonPayload.putAll(parsed);
        }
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
                .findFirst();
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
        return value.replace("\\\"", "\"").replace("\\\\", "\\");
    }

    private static String escapeJava(String value) {
        return value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
    }
}
