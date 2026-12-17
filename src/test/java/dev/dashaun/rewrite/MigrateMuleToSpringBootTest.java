package dev.dashaun.rewrite;

import org.junit.jupiter.api.Test;
import org.openrewrite.ExecutionContext;
import org.openrewrite.InMemoryExecutionContext;
import org.openrewrite.maven.MavenExecutionContextView;
import org.openrewrite.maven.MavenSettings;
import org.openrewrite.test.RewriteTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.openrewrite.java.Assertions.java;
import static org.openrewrite.maven.Assertions.pomXml;
import static org.openrewrite.test.SourceSpecs.text;
import static org.openrewrite.xml.Assertions.xml;

class MigrateMuleToSpringBootTest implements RewriteTest {

    @Test
    void generatesSpringIntegrationFlowFromMuleEeTransformXml() {
        rewriteRun(
                spec -> spec.recipe(new MigrateMuleToSpringBoot()),
                xml(
                        """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <mule xmlns="http://www.mulesoft.org/schema/mule/core"
                              xmlns:http="http://www.mulesoft.org/schema/mule/http"
                              xmlns:ee="http://www.mulesoft.org/schema/mule/ee/core">
                            <http:listener-config name="HTTP_Listener_config">
                                <http:listener-connection host="0.0.0.0" port="8081"/>
                            </http:listener-config>
                            <flow name="hello-flow">
                                <http:listener config-ref="HTTP_Listener_config" path="/hello" allowedMethods="GET"/>
                                <logger level="INFO" message="Received request for /hello"/>
                                <ee:transform>
                                    <ee:message>
                                        <ee:set-payload><![CDATA[%dw 2.0
                        output application/json
                        ---
                        {
                            "message": "Hello from MuleSoft!"
                        }]]></ee:set-payload>
                                    </ee:message>
                                </ee:transform>
                            </flow>
                        </mule>
                        """,
                        spec -> spec.path("src/main/mule/hello-api.xml")
                ),
                java(
                        null,
                        """
                        package dev.dashaun.spring;

                        import org.springframework.boot.SpringApplication;
                        import org.springframework.boot.autoconfigure.SpringBootApplication;

                        @SpringBootApplication
                        public class Application {

                            public static void main(String[] args) {
                                SpringApplication.run(Application.class, args);
                            }
                        }
                        """,
                        spec -> spec.path("src/main/java/dev/dashaun/spring/Application.java")
                ),
                java(
                        null,
                        """
                        package dev.dashaun.spring;

                        import org.springframework.context.annotation.Bean;
                        import org.springframework.context.annotation.Configuration;
                        import org.springframework.http.HttpMethod;
                        import org.springframework.integration.dsl.IntegrationFlow;
                        import org.springframework.integration.handler.LoggingHandler;
                        import org.springframework.integration.http.dsl.Http;

                        import java.util.Map;

                        @Configuration
                        public class IntegrationConfig {

                            @Bean
                            public IntegrationFlow helloFlow() {
                                return IntegrationFlow
                                        .from(Http.inboundGateway("/hello")
                                                .requestMapping(mapping -> mapping.methods(HttpMethod.GET)))
                                        .log(LoggingHandler.Level.INFO, message -> "Received request for /hello")
                                        .handle((payload, headers) -> Map.of("message", "Hello from MuleSoft!"))
                                        .get();
                            }
                        }
                        """,
                        spec -> spec.path("src/main/java/dev/dashaun/spring/IntegrationConfig.java")
                ),
                text(
                        null,
                        "server.port=8081\n",
                        spec -> spec.path("src/main/resources/application.properties")
                )
        );
    }

    @Test
    void generatesSpringIntegrationFlowFromMuleKernelSetPayload() {
        rewriteRun(
                spec -> spec.recipe(new MigrateMuleToSpringBoot()),
                xml(
                        """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <mule xmlns="http://www.mulesoft.org/schema/mule/core"
                              xmlns:http="http://www.mulesoft.org/schema/mule/http">
                            <http:listener-config name="HTTP_Listener_config">
                                <http:listener-connection host="0.0.0.0" port="8081"/>
                            </http:listener-config>
                            <flow name="hello-flow">
                                <http:listener config-ref="HTTP_Listener_config" path="/hello" allowedMethods="GET"/>
                                <logger level="INFO" message="Received request for /hello"/>
                                <set-payload value='{"message": "Hello from MuleSoft!"}' mimeType="application/json"/>
                            </flow>
                        </mule>
                        """,
                        spec -> spec.path("src/main/mule/hello-api.xml")
                ),
                java(
                        null,
                        """
                        package dev.dashaun.spring;

                        import org.springframework.boot.SpringApplication;
                        import org.springframework.boot.autoconfigure.SpringBootApplication;

                        @SpringBootApplication
                        public class Application {

                            public static void main(String[] args) {
                                SpringApplication.run(Application.class, args);
                            }
                        }
                        """,
                        spec -> spec.path("src/main/java/dev/dashaun/spring/Application.java")
                ),
                java(
                        null,
                        """
                        package dev.dashaun.spring;

                        import org.springframework.context.annotation.Bean;
                        import org.springframework.context.annotation.Configuration;
                        import org.springframework.http.HttpMethod;
                        import org.springframework.integration.dsl.IntegrationFlow;
                        import org.springframework.integration.handler.LoggingHandler;
                        import org.springframework.integration.http.dsl.Http;

                        import java.util.Map;

                        @Configuration
                        public class IntegrationConfig {

                            @Bean
                            public IntegrationFlow helloFlow() {
                                return IntegrationFlow
                                        .from(Http.inboundGateway("/hello")
                                                .requestMapping(mapping -> mapping.methods(HttpMethod.GET)))
                                        .log(LoggingHandler.Level.INFO, message -> "Received request for /hello")
                                        .handle((payload, headers) -> Map.of("message", "Hello from MuleSoft!"))
                                        .get();
                            }
                        }
                        """,
                        spec -> spec.path("src/main/java/dev/dashaun/spring/IntegrationConfig.java")
                ),
                text(
                        null,
                        "server.port=8081\n",
                        spec -> spec.path("src/main/resources/application.properties")
                )
        );
    }

    @Test
    void addsTodoCommentForComplexDataWeaveTransform() {
        rewriteRun(
                spec -> spec.recipe(new MigrateMuleToSpringBoot()),
                xml(
                        """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <mule xmlns="http://www.mulesoft.org/schema/mule/core"
                              xmlns:http="http://www.mulesoft.org/schema/mule/http"
                              xmlns:ee="http://www.mulesoft.org/schema/mule/ee/core">
                            <http:listener-config name="HTTP_Listener_config">
                                <http:listener-connection host="0.0.0.0" port="9090"/>
                            </http:listener-config>
                            <flow name="orders-flow">
                                <http:listener config-ref="HTTP_Listener_config" path="/orders" allowedMethods="POST"/>
                                <logger level="DEBUG" message="Transforming order payload"/>
                                <ee:transform>
                                    <ee:message>
                                        <ee:set-payload><![CDATA[%dw 2.0
                        output application/json
                        ---
                        payload.items map ((item) -> { id: item.sku })]]></ee:set-payload>
                                    </ee:message>
                                </ee:transform>
                            </flow>
                        </mule>
                        """,
                        spec -> spec.path("src/main/mule/orders-api.xml")
                ),
                java(
                        null,
                        """
                        package dev.dashaun.spring;

                        import org.springframework.boot.SpringApplication;
                        import org.springframework.boot.autoconfigure.SpringBootApplication;

                        @SpringBootApplication
                        public class Application {

                            public static void main(String[] args) {
                                SpringApplication.run(Application.class, args);
                            }
                        }
                        """,
                        spec -> spec.path("src/main/java/dev/dashaun/spring/Application.java")
                ),
                java(
                        null,
                        """
                        package dev.dashaun.spring;

                        import org.springframework.context.annotation.Bean;
                        import org.springframework.context.annotation.Configuration;
                        import org.springframework.http.HttpMethod;
                        import org.springframework.integration.dsl.IntegrationFlow;
                        import org.springframework.integration.handler.LoggingHandler;
                        import org.springframework.integration.http.dsl.Http;

                        import java.util.Map;

                        @Configuration
                        public class IntegrationConfig {

                            @Bean
                            public IntegrationFlow ordersFlow() {
                                return IntegrationFlow
                                        .from(Http.inboundGateway("/orders")
                                                .requestMapping(mapping -> mapping.methods(HttpMethod.POST)))
                                        .log(LoggingHandler.Level.DEBUG, message -> "Transforming order payload")
                                        .handle((payload, headers) -> {
                                            // TODO: Manual review required - <ee:transform> in Mule flow 'orders-flow' contains complex DataWeave expression.
                                            // DataWeave: %dw 2.0
                                            // DataWeave: output application/json
                                            // DataWeave: ---
                                            // DataWeave: payload.items map ((item) -> { id: item.sku })
                                            return Map.of("status", "TODO: migrate DataWeave transform");
                                        })
                                        .get();
                            }
                        }
                        """,
                        spec -> spec.path("src/main/java/dev/dashaun/spring/IntegrationConfig.java")
                ),
                text(
                        null,
                        "server.port=9090\n",
                        spec -> spec.path("src/main/resources/application.properties")
                )
        );
    }

    @Test
    void compositePipelineTransformsPomGeneratesSpringIntegrationFilesAndDeletesLegacyMuleFiles() {
        ExecutionContext ctx = new InMemoryExecutionContext(t -> {
            throw new AssertionError("Unexpected error during rewrite test", t);
        });
        MavenExecutionContextView.view(ctx)
                .setMavenSettings(new MavenSettings(null, null, null, null, null));

        rewriteRun(
                spec -> spec
                        .executionContext(ctx)
                        .recipeFromResources("dev.dashaun.MuleToSpringBootPipeline"),
                pomXml(
                        """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <project xmlns="http://maven.apache.org/POM/4.0.0"
                                 xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                                 xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
                            <modelVersion>4.0.0</modelVersion>

                            <groupId>dev.dashaun</groupId>
                            <artifactId>mulesoft-example</artifactId>
                            <version>1.0.0-SNAPSHOT</version>
                            <packaging>mule-application</packaging>

                            <properties>
                                <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
                                <app.runtime>4.9.0</app.runtime>
                                <mule.maven.plugin.version>4.3.1</mule.maven.plugin.version>
                            </properties>

                            <dependencies>
                                <dependency>
                                    <groupId>org.mule.connectors</groupId>
                                    <artifactId>mule-http-connector</artifactId>
                                    <version>1.10.5</version>
                                    <classifier>mule-plugin</classifier>
                                </dependency>
                                <dependency>
                                    <groupId>org.junit.jupiter</groupId>
                                    <artifactId>junit-jupiter</artifactId>
                                    <version>6.0.3</version>
                                    <scope>test</scope>
                                </dependency>
                            </dependencies>

                            <build>
                                <plugins>
                                    <plugin>
                                        <groupId>org.mule.tools.maven</groupId>
                                        <artifactId>mule-maven-plugin</artifactId>
                                        <version>${mule.maven.plugin.version}</version>
                                        <extensions>true</extensions>
                                    </plugin>
                                </plugins>
                            </build>

                            <repositories>
                                <repository>
                                    <id>mulesoft-releases</id>
                                    <url>https://repository.mulesoft.org/releases/</url>
                                </repository>
                            </repositories>

                            <pluginRepositories>
                                <pluginRepository>
                                    <id>mulesoft-releases</id>
                                    <url>https://repository.mulesoft.org/releases/</url>
                                </pluginRepository>
                            </pluginRepositories>
                        </project>
                        """,
                        spec -> spec.after(after -> {
                            assertThat(after)
                                    .doesNotContain("org.mule")
                                    .doesNotContain("mule-application")
                                    .doesNotContain("<packaging>")
                                    .doesNotContain("mulesoft-releases")
                                    .doesNotContain("app.runtime")
                                    .contains("<artifactId>spring-boot-starter-parent</artifactId>")
                                    .contains("<version>4.1.3</version>")
                                    .contains("<artifactId>spring-boot-starter-web</artifactId>")
                                    .contains("<artifactId>spring-boot-starter-integration</artifactId>")
                                    .contains("<artifactId>spring-integration-http</artifactId>")
                                    .doesNotContain("<artifactId>spring-boot-starter-web</artifactId>\n            <scope>test</scope>")
                                    .contains("<artifactId>spring-boot-maven-plugin</artifactId>");
                            return after;
                        })
                ),
                xml(
                        """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <mule xmlns="http://www.mulesoft.org/schema/mule/core"
                              xmlns:http="http://www.mulesoft.org/schema/mule/http">
                            <http:listener-config name="HTTP_Listener_config">
                                <http:listener-connection host="0.0.0.0" port="8081"/>
                            </http:listener-config>
                            <flow name="hello-flow">
                                <http:listener config-ref="HTTP_Listener_config" path="/hello" allowedMethods="GET"/>
                                <logger level="INFO" message="Received request for /hello"/>
                                <set-payload value='{"message": "Hello from MuleSoft!"}' mimeType="application/json"/>
                            </flow>
                        </mule>
                        """,
                        (String) null,
                        spec -> spec.path("src/main/mule/hello-api.xml")
                ),
                text(
                        """
                        {
                          "minMuleVersion": "4.9.0",
                          "javaSpecificationVersions": ["17"]
                        }
                        """,
                        (String) null,
                        spec -> spec.path("mule-artifact.json")
                ),
                java(
                        null,
                        """
                        package dev.dashaun.spring;

                        import org.springframework.boot.SpringApplication;
                        import org.springframework.boot.autoconfigure.SpringBootApplication;

                        @SpringBootApplication
                        public class MulesoftExampleApplication {

                            public static void main(String[] args) {
                                SpringApplication.run(MulesoftExampleApplication.class, args);
                            }
                        }
                        """,
                        spec -> spec.path("src/main/java/dev/dashaun/spring/MulesoftExampleApplication.java")
                ),
                java(
                        null,
                        """
                        package dev.dashaun.spring;

                        import org.springframework.context.annotation.Bean;
                        import org.springframework.context.annotation.Configuration;
                        import org.springframework.http.HttpMethod;
                        import org.springframework.integration.dsl.IntegrationFlow;
                        import org.springframework.integration.handler.LoggingHandler;
                        import org.springframework.integration.http.dsl.Http;

                        import java.util.Map;

                        @Configuration
                        public class MulesoftExampleIntegrationConfig {

                            @Bean
                            public IntegrationFlow helloFlow() {
                                return IntegrationFlow
                                        .from(Http.inboundGateway("/hello")
                                                .requestMapping(mapping -> mapping.methods(HttpMethod.GET)))
                                        .log(LoggingHandler.Level.INFO, message -> "Received request for /hello")
                                        .handle((payload, headers) -> Map.of("message", "Hello from MuleSoft!"))
                                        .get();
                            }
                        }
                        """,
                        spec -> spec.path("src/main/java/dev/dashaun/spring/MulesoftExampleIntegrationConfig.java")
                ),
                text(
                        null,
                        "server.port=8081\n",
                        spec -> spec.path("src/main/resources/application.properties")
                )
        );
    }

    private static final String APPLICATION_JAVA = """
            package dev.dashaun.spring;

            import org.springframework.boot.SpringApplication;
            import org.springframework.boot.autoconfigure.SpringBootApplication;

            @SpringBootApplication
            public class Application {

                public static void main(String[] args) {
                    SpringApplication.run(Application.class, args);
                }
            }
            """;

    private static String singleFlowConfig(String methodName, String path, String handle) {
        return """
                package dev.dashaun.spring;

                import org.springframework.context.annotation.Bean;
                import org.springframework.context.annotation.Configuration;
                import org.springframework.http.HttpMethod;
                import org.springframework.integration.dsl.IntegrationFlow;
                import org.springframework.integration.http.dsl.Http;

                @Configuration
                public class IntegrationConfig {

                    @Bean
                    public IntegrationFlow %s() {
                        return IntegrationFlow
                                .from(Http.inboundGateway("%s")
                                        .requestMapping(mapping -> mapping.methods(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.POST, HttpMethod.PUT, HttpMethod.PATCH, HttpMethod.DELETE, HttpMethod.OPTIONS)))
                                %s
                                .get();
                    }
                }
                """.formatted(methodName, path, handle);
    }

    private static String literalFlowXml(String port) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <mule xmlns="http://www.mulesoft.org/schema/mule/core"
                      xmlns:http="http://www.mulesoft.org/schema/mule/http">
                    <http:listener-config name="HTTP_Listener_config">
                        <http:listener-connection host="0.0.0.0" port="%s"/>
                    </http:listener-config>
                    <flow name="hellomuleFlow">
                        <http:listener config-ref="HTTP_Listener_config" path="/hellomule"/>
                        <set-payload value="Hello Mule"/>
                    </flow>
                </mule>
                """.formatted(port);
    }

    @Test
    void literalSetPayloadReturnsPlainString() {
        // Mirrors mulesoft-developers/getting-started-hello-mule: a set-payload without #[...] is a literal, not DataWeave.
        rewriteRun(
                spec -> spec.recipe(new MigrateMuleToSpringBoot()),
                xml(literalFlowXml("8081"), spec -> spec.path("src/main/mule/hellomule.xml")),
                java(null, APPLICATION_JAVA, spec -> spec.path("src/main/java/dev/dashaun/spring/Application.java")),
                java(
                        null,
                        singleFlowConfig("hellomuleFlow", "/hellomule", ".handle((payload, headers) -> \"Hello Mule\")"),
                        spec -> spec.path("src/main/java/dev/dashaun/spring/IntegrationConfig.java")
                ),
                text(null, "server.port=8081\n", spec -> spec.path("src/main/resources/application.properties"))
        );
    }

    @Test
    void staticDataWeaveStringReturnsPlainString() {
        rewriteRun(
                spec -> spec.recipe(new MigrateMuleToSpringBoot()),
                xml(
                        """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <mule xmlns="http://www.mulesoft.org/schema/mule/core"
                              xmlns:http="http://www.mulesoft.org/schema/mule/http"
                              xmlns:ee="http://www.mulesoft.org/schema/mule/ee/core">
                            <http:listener-config name="HTTP_Listener_config">
                                <http:listener-connection host="0.0.0.0" port="8081"/>
                            </http:listener-config>
                            <flow name="helloworld-flow">
                                <http:listener config-ref="HTTP_Listener_config" path="/hello"/>
                                <ee:transform>
                                    <ee:message>
                                        <ee:set-payload><![CDATA[%dw 2.0
                        output text/plain
                        ---
                        "Hello World! If you can read this, it worked."]]></ee:set-payload>
                                    </ee:message>
                                </ee:transform>
                            </flow>
                        </mule>
                        """,
                        spec -> spec.path("src/main/mule/helloworld.xml")
                ),
                java(null, APPLICATION_JAVA, spec -> spec.path("src/main/java/dev/dashaun/spring/Application.java")),
                java(
                        null,
                        singleFlowConfig("helloworldFlow", "/hello",
                                ".handle((payload, headers) -> \"Hello World! If you can read this, it worked.\")"),
                        spec -> spec.path("src/main/java/dev/dashaun/spring/IntegrationConfig.java")
                ),
                text(null, "server.port=8081\n", spec -> spec.path("src/main/resources/application.properties"))
        );
    }

    @Test
    void resolvesPortPlaceholderFromReferencedPropertiesFile() {
        // Mirrors mulesoft-developers/global-elements-properties-files: the port is a ${...} placeholder.
        rewriteRun(
                spec -> spec.recipe(new MigrateMuleToSpringBoot()),
                xml(
                        """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <mule xmlns="http://www.mulesoft.org/schema/mule/core"
                              xmlns:http="http://www.mulesoft.org/schema/mule/http">
                            <configuration-properties file="local.properties"/>
                            <http:listener-config name="HTTP_Listener_config">
                                <http:listener-connection host="${http.listener.host}" port="${http.listener.port}"/>
                            </http:listener-config>
                        </mule>
                        """,
                        spec -> spec.path("src/main/mule/global.xml")
                ),
                xml(
                        """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <mule xmlns="http://www.mulesoft.org/schema/mule/core"
                              xmlns:http="http://www.mulesoft.org/schema/mule/http">
                            <flow name="hellomuleFlow">
                                <http:listener config-ref="HTTP_Listener_config" path="/hellomule"/>
                                <set-payload value="Hello Mule"/>
                            </flow>
                        </mule>
                        """,
                        spec -> spec.path("src/main/mule/hellomule.xml")
                ),
                text("http.listener.port=9999\n", spec -> spec.path("src/main/resources/dev.properties")),
                text("http.listener.host=0.0.0.0\nhttp.listener.port=8082\n",
                        spec -> spec.path("src/main/resources/local.properties")),
                java(null, APPLICATION_JAVA, spec -> spec.path("src/main/java/dev/dashaun/spring/Application.java")),
                java(
                        null,
                        singleFlowConfig("hellomuleFlow", "/hellomule", ".handle((payload, headers) -> \"Hello Mule\")"),
                        spec -> spec.path("src/main/java/dev/dashaun/spring/IntegrationConfig.java")
                ),
                text(null, "server.port=${http.listener.port:8082}\n",
                        spec -> spec.path("src/main/resources/application.properties"))
        );
    }

    @Test
    void resolvesPortPlaceholderFromYamlProperties() {
        rewriteRun(
                spec -> spec.recipe(new MigrateMuleToSpringBoot()),
                xml(
                        literalFlowXml("${http.listener.port}"),
                        spec -> spec.path("src/main/mule/hellomule.xml")
                ),
                text(
                        """
                        # local settings
                        http:
                          listener:
                            host: "0.0.0.0"
                            port: "9091"
                        """,
                        spec -> spec.path("src/main/resources/config.yaml")
                ),
                java(null, APPLICATION_JAVA, spec -> spec.path("src/main/java/dev/dashaun/spring/Application.java")),
                java(
                        null,
                        singleFlowConfig("hellomuleFlow", "/hellomule", ".handle((payload, headers) -> \"Hello Mule\")"),
                        spec -> spec.path("src/main/java/dev/dashaun/spring/IntegrationConfig.java")
                ),
                text(null, "server.port=${http.listener.port:9091}\n",
                        spec -> spec.path("src/main/resources/application.properties"))
        );
    }

    @Test
    void ignoresMuleFilesInBuildOutput() {
        // Mirrors ashokgit2024/WorldTimeAPI2024, which commits target/ with a copy of every flow.
        rewriteRun(
                spec -> spec.recipe(new MigrateMuleToSpringBoot()),
                xml(literalFlowXml("8084"), spec -> spec.path("src/main/mule/hellomule.xml")),
                xml(literalFlowXml("8085"),
                        spec -> spec.path("target/META-INF/mule-src/hellomule/src/main/mule/hellomule.xml")),
                java(null, APPLICATION_JAVA, spec -> spec.path("src/main/java/dev/dashaun/spring/Application.java")),
                java(
                        null,
                        singleFlowConfig("hellomuleFlow", "/hellomule", ".handle((payload, headers) -> \"Hello Mule\")"),
                        spec -> spec.path("src/main/java/dev/dashaun/spring/IntegrationConfig.java")
                ),
                text(null, "server.port=8084\n", spec -> spec.path("src/main/resources/application.properties"))
        );
    }

    @Test
    void pipelineKeepsMuleFilesWhenFlowsNeedManualReview() {
        // Mirrors Narsing-s/calculator-api: an APIkit router with error handling, and routed flows with no listener.
        rewriteRun(
                spec -> spec.recipeFromResources("dev.dashaun.MuleToSpringBootPipeline"),
                xml(
                        """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <mule xmlns="http://www.mulesoft.org/schema/mule/core"
                              xmlns:http="http://www.mulesoft.org/schema/mule/http"
                              xmlns:apikit="http://www.mulesoft.org/schema/mule/mule-apikit"
                              xmlns:ee="http://www.mulesoft.org/schema/mule/ee/core">
                            <http:listener-config name="api-httpListenerConfig">
                                <http:listener-connection host="0.0.0.0" port="8081"/>
                            </http:listener-config>
                            <flow name="api-main">
                                <http:listener config-ref="api-httpListenerConfig" path="/api/*">
                                    <http:response statusCode="#[vars.httpStatus default 200]"/>
                                </http:listener>
                                <apikit:router config-ref="api-config"/>
                                <error-handler>
                                    <on-error-propagate type="APIKIT:BAD_REQUEST">
                                        <ee:transform>
                                            <ee:message>
                                                <ee:set-payload><![CDATA[{"message": "Bad request"}]]></ee:set-payload>
                                            </ee:message>
                                        </ee:transform>
                                    </on-error-propagate>
                                </error-handler>
                            </flow>
                            <flow name="get:\\orders:api-config">
                                <set-payload value="#[payload]"/>
                            </flow>
                        </mule>
                        """,
                        spec -> spec.path("src/main/mule/api.xml")
                ),
                text("{\"minMuleVersion\": \"4.9.0\"}\n", spec -> spec.path("mule-artifact.json")),
                java(null, APPLICATION_JAVA, spec -> spec.path("src/main/java/dev/dashaun/spring/Application.java")),
                java(
                        null,
                        """
                        package dev.dashaun.spring;

                        import org.springframework.context.annotation.Bean;
                        import org.springframework.context.annotation.Configuration;
                        import org.springframework.http.HttpMethod;
                        import org.springframework.integration.dsl.IntegrationFlow;
                        import org.springframework.integration.http.dsl.Http;

                        import java.util.Map;

                        @Configuration
                        public class IntegrationConfig {

                            @Bean
                            public IntegrationFlow apiMain() {
                                return IntegrationFlow
                                        .from(Http.inboundGateway("/api/*")
                                                .requestMapping(mapping -> mapping.methods(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.POST, HttpMethod.PUT, HttpMethod.PATCH, HttpMethod.DELETE, HttpMethod.OPTIONS)))
                                        .handle((payload, headers) -> {
                                            // TODO: Manual review required - Mule flow 'api-main' uses elements this recipe does not migrate: http:response, apikit:router, error-handler.
                                            // The original flow is still in src/main/mule.
                                            throw new UnsupportedOperationException("Mule flow 'api-main' has not been migrated yet");
                                        })
                                        .get();
                            }

                            @Bean
                            public IntegrationFlow getOrdersApiConfig() {
                                return flow -> flow
                                        .handle((payload, headers) -> {
                                            // TODO: Manual review required - <set-payload> in Mule flow 'get:\\\\orders:api-config' contains complex DataWeave expression.
                                            // DataWeave: payload
                                            return Map.of("status", "TODO: migrate DataWeave transform");
                                        });
                            }
                        }
                        """,
                        spec -> spec.path("src/main/java/dev/dashaun/spring/IntegrationConfig.java")
                ),
                text(null, "server.port=8081\n", spec -> spec.path("src/main/resources/application.properties"))
        );
    }

    @Test
    void keepsMuleFilesAndStillBuildsWhenNoFlowHasHttpListener() {
        // Mirrors Benevanio/MuleTransformations (flows with no source) and scheduler-driven flows, which used to be
        // deleted with nothing generated.
        rewriteRun(
                spec -> spec.recipe(new MigrateMuleToSpringBoot(true)),
                xml(
                        """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <mule xmlns="http://www.mulesoft.org/schema/mule/core"
                              xmlns:ee="http://www.mulesoft.org/schema/mule/ee/core">
                            <flow name="coercion-flow">
                                <ee:transform>
                                    <ee:message>
                                        <ee:set-payload><![CDATA[%dw 2.0
                        output application/json
                        ---
                        { total: "42" as Number }]]></ee:set-payload>
                                    </ee:message>
                                </ee:transform>
                            </flow>
                            <flow name="nightly-flow">
                                <scheduler>
                                    <scheduling-strategy><fixed-frequency frequency="60000"/></scheduling-strategy>
                                </scheduler>
                                <logger level="INFO" message="tick"/>
                            </flow>
                        </mule>
                        """,
                        spec -> spec.path("src/main/mule/coercion.xml")
                ),
                text("{\"minMuleVersion\": \"4.4.0\"}\n", spec -> spec.path("mule-artifact.json")),
                java(null, APPLICATION_JAVA, spec -> spec.path("src/main/java/dev/dashaun/spring/Application.java")),
                java(
                        null,
                        """
                        package dev.dashaun.spring;

                        import org.springframework.context.annotation.Bean;
                        import org.springframework.context.annotation.Configuration;
                        import org.springframework.integration.dsl.IntegrationFlow;

                        import java.util.Map;

                        // TODO: Manual review required - these Mule flows start from a source this recipe does not
                        // migrate (only HTTP listeners are supported). They are still in src/main/mule:
                        // - nightly-flow
                        @Configuration
                        public class IntegrationConfig {

                            @Bean
                            public IntegrationFlow coercionFlow() {
                                return flow -> flow
                                        .handle((payload, headers) -> {
                                            // TODO: Manual review required - <ee:transform> in Mule flow 'coercion-flow' contains complex DataWeave expression.
                                            // DataWeave: %dw 2.0
                                            // DataWeave: output application/json
                                            // DataWeave: ---
                                            // DataWeave: { total: "42" as Number }
                                            return Map.of("status", "TODO: migrate DataWeave transform");
                                        });
                            }
                        }
                        """,
                        spec -> spec.path("src/main/java/dev/dashaun/spring/IntegrationConfig.java")
                )
        );
    }

    @Test
    void deletesMuleFilesWhenEveryFlowMigrated() {
        rewriteRun(
                spec -> spec.recipe(new MigrateMuleToSpringBoot(true)),
                xml(literalFlowXml("8081"), (String) null, spec -> spec.path("src/main/mule/hellomule.xml")),
                text("{\"minMuleVersion\": \"4.4.0\"}\n", (String) null, spec -> spec.path("mule-artifact.json")),
                java(null, APPLICATION_JAVA, spec -> spec.path("src/main/java/dev/dashaun/spring/Application.java")),
                java(
                        null,
                        singleFlowConfig("hellomuleFlow", "/hellomule", ".handle((payload, headers) -> \"Hello Mule\")"),
                        spec -> spec.path("src/main/java/dev/dashaun/spring/IntegrationConfig.java")
                ),
                text(null, "server.port=8081\n", spec -> spec.path("src/main/resources/application.properties"))
        );
    }
    @Test
    void prefixesListenerPathWithBasePath() {
        // Mirrors ashokgit2024/WorldTimeAPI2024: basePath="/timezone" with path="/{region}/{city}".
        rewriteRun(
                spec -> spec.recipe(new MigrateMuleToSpringBoot()),
                xml(
                        """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <mule xmlns="http://www.mulesoft.org/schema/mule/core"
                              xmlns:http="http://www.mulesoft.org/schema/mule/http">
                            <http:listener-config name="HTTP_Listener_config" basePath="/timezone/">
                                <http:listener-connection host="0.0.0.0" port="8084"/>
                            </http:listener-config>
                            <flow name="world-time-flow">
                                <http:listener config-ref="HTTP_Listener_config" path="/{region}/{city}" allowedMethods="GET"/>
                                <set-payload value="ok"/>
                            </flow>
                        </mule>
                        """,
                        spec -> spec.path("src/main/mule/world-time.xml")
                ),
                java(null, APPLICATION_JAVA, spec -> spec.path("src/main/java/dev/dashaun/spring/Application.java")),
                java(
                        null,
                        """
                        package dev.dashaun.spring;

                        import org.springframework.context.annotation.Bean;
                        import org.springframework.context.annotation.Configuration;
                        import org.springframework.http.HttpMethod;
                        import org.springframework.integration.dsl.IntegrationFlow;
                        import org.springframework.integration.http.dsl.Http;

                        @Configuration
                        public class IntegrationConfig {

                            @Bean
                            public IntegrationFlow worldTimeFlow() {
                                return IntegrationFlow
                                        .from(Http.inboundGateway("/timezone/{region}/{city}")
                                                .requestMapping(mapping -> mapping.methods(HttpMethod.GET)))
                                        .handle((payload, headers) -> "ok")
                                        .get();
                            }
                        }
                        """,
                        spec -> spec.path("src/main/java/dev/dashaun/spring/IntegrationConfig.java")
                ),
                text(null, "server.port=8084\n", spec -> spec.path("src/main/resources/application.properties"))
        );
    }

    @Test
    void translatesPayloadInLoggerExpressions() {
        // Mirrors erickjones2/muledemo and Benevanio/scatter-gather, which log #[payload].
        rewriteRun(
                spec -> spec.recipe(new MigrateMuleToSpringBoot(true)),
                xml(
                        """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <mule xmlns="http://www.mulesoft.org/schema/mule/core"
                              xmlns:http="http://www.mulesoft.org/schema/mule/http">
                            <http:listener-config name="HTTP_Listener_config">
                                <http:listener-connection host="0.0.0.0" port="9087"/>
                            </http:listener-config>
                            <flow name="test-flow">
                                <http:listener config-ref="HTTP_Listener_config" path="/test" allowedMethods="POST"/>
                                <logger level="INFO" message="#[payload]"/>
                                <logger level="INFO" message="Final #[payload]"/>
                                <logger level="WARN" message="Request #[attributes.requestPath]"/>
                                <set-payload value="ok"/>
                            </flow>
                        </mule>
                        """,
                        spec -> spec.path("src/main/mule/test.xml")
                ),
                java(null, APPLICATION_JAVA, spec -> spec.path("src/main/java/dev/dashaun/spring/Application.java")),
                java(
                        null,
                        """
                        package dev.dashaun.spring;

                        import org.springframework.context.annotation.Bean;
                        import org.springframework.context.annotation.Configuration;
                        import org.springframework.http.HttpMethod;
                        import org.springframework.integration.dsl.IntegrationFlow;
                        import org.springframework.integration.handler.LoggingHandler;
                        import org.springframework.integration.http.dsl.Http;

                        @Configuration
                        public class IntegrationConfig {

                            @Bean
                            public IntegrationFlow testFlow() {
                                return IntegrationFlow
                                        .from(Http.inboundGateway("/test")
                                                .requestMapping(mapping -> mapping.methods(HttpMethod.POST)))
                                        .log(LoggingHandler.Level.INFO, message -> message.getPayload())
                                        .log(LoggingHandler.Level.INFO, message -> "Final " + message.getPayload())
                                        // TODO: Manual review required - logger expression kept as literal text: Request #[attributes.requestPath]
                                        .log(LoggingHandler.Level.WARN, message -> "Request #[attributes.requestPath]")
                                        .handle((payload, headers) -> "ok")
                                        .get();
                            }
                        }
                        """,
                        spec -> spec.path("src/main/java/dev/dashaun/spring/IntegrationConfig.java")
                ),
                text(null, "server.port=9087\n", spec -> spec.path("src/main/resources/application.properties"))
        );
    }
    private static final String ALL_METHODS = "HttpMethod.GET, HttpMethod.HEAD, HttpMethod.POST, HttpMethod.PUT, "
            + "HttpMethod.PATCH, HttpMethod.DELETE, HttpMethod.OPTIONS";

    @Test
    void migratesFlowRefSubFlowHttpRequestSetVariableAndForeach() {
        // Ports of Spring Boot Migrator's FlowRef, HttpRequest, SetProperty and Foreach translators to Mule 4.
        rewriteRun(
                spec -> spec.recipe(new MigrateMuleToSpringBoot(true)),
                xml(
                        """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <mule xmlns="http://www.mulesoft.org/schema/mule/core"
                              xmlns:http="http://www.mulesoft.org/schema/mule/http">
                            <http:listener-config name="api">
                                <http:listener-connection host="0.0.0.0" port="8081"/>
                            </http:listener-config>
                            <http:request-config name="upstream" basePath="/v1">
                                <http:request-connection protocol="HTTPS" host="api.example.com" port="443"/>
                            </http:request-config>
                            <flow name="orders-flow">
                                <http:listener config-ref="api" path="/orders" allowedMethods="GET"/>
                                <set-variable variableName="source" value="mule"/>
                                <set-variable variableName="original" value="#[payload]"/>
                                <flow-ref name="fetch-orders"/>
                                <foreach>
                                    <logger level="INFO" message="Order #[payload]"/>
                                </foreach>
                            </flow>
                            <sub-flow name="fetch-orders">
                                <http:request method="GET" config-ref="upstream" path="/orders"/>
                            </sub-flow>
                        </mule>
                        """,
                        (String) null,
                        spec -> spec.path("src/main/mule/orders.xml")
                ),
                java(null, APPLICATION_JAVA, spec -> spec.path("src/main/java/dev/dashaun/spring/Application.java")),
                java(
                        null,
                        """
                        package dev.dashaun.spring;

                        import org.springframework.context.annotation.Bean;
                        import org.springframework.context.annotation.Configuration;
                        import org.springframework.http.HttpMethod;
                        import org.springframework.integration.dsl.IntegrationFlow;
                        import org.springframework.integration.handler.LoggingHandler;
                        import org.springframework.integration.http.dsl.Http;

                        @Configuration
                        public class IntegrationConfig {

                            @Bean
                            public IntegrationFlow ordersFlow() {
                                return IntegrationFlow
                                        .from(Http.inboundGateway("/orders")
                                                .requestMapping(mapping -> mapping.methods(HttpMethod.GET)))
                                        .enrichHeaders(h -> h.header("source", "mule", true))
                                        .enrichHeaders(h -> h.headerFunction("original", message -> message.getPayload(), true))
                                        .gateway("fetchOrders.input")
                                        .split()
                                        .log(LoggingHandler.Level.INFO, message -> "Order " + message.getPayload())
                                        .aggregate()
                                        .get();
                            }

                            @Bean
                            public IntegrationFlow fetchOrders() {
                                return flow -> flow
                                        .headerFilter("accept-encoding")
                                        .handle(Http.outboundGateway("https://api.example.com/v1/orders")
                                                .httpMethod(HttpMethod.GET)
                                                .expectedResponseType(String.class));
                            }
                        }
                        """,
                        spec -> spec.path("src/main/java/dev/dashaun/spring/IntegrationConfig.java")
                ),
                text(null, "server.port=8081\n", spec -> spec.path("src/main/resources/application.properties"))
        );
    }

    @Test
    void flagsUntranslatedPartsOfPortedElementsForReview() {
        rewriteRun(
                spec -> spec.recipe(new MigrateMuleToSpringBoot(true)),
                xml(
                        """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <mule xmlns="http://www.mulesoft.org/schema/mule/core"
                              xmlns:http="http://www.mulesoft.org/schema/mule/http">
                            <http:listener-config name="api">
                                <http:listener-connection host="0.0.0.0" port="8081"/>
                            </http:listener-config>
                            <flow name="review-flow">
                                <http:listener config-ref="api" path="/review"/>
                                <set-variable variableName="id" value="#[attributes.queryParams.id]"/>
                                <foreach collection="#[payload.items]">
                                    <set-payload value="item"/>
                                </foreach>
                                <http:request method="POST" url="${backend.url}/submit">
                                    <http:query-params>#[{id: vars.id}]</http:query-params>
                                </http:request>
                            </flow>
                        </mule>
                        """,
                        spec -> spec.path("src/main/mule/review.xml")
                ),
                text("backend.url=http://localhost:9000\n", spec -> spec.path("src/main/resources/config.properties")),
                java(null, APPLICATION_JAVA, spec -> spec.path("src/main/java/dev/dashaun/spring/Application.java")),
                java(
                        null,
                        """
                        package dev.dashaun.spring;

                        import org.springframework.context.annotation.Bean;
                        import org.springframework.context.annotation.Configuration;
                        import org.springframework.http.HttpMethod;
                        import org.springframework.integration.dsl.IntegrationFlow;
                        import org.springframework.integration.http.dsl.Http;

                        @Configuration
                        public class IntegrationConfig {

                            @Bean
                            public IntegrationFlow reviewFlow() {
                                return IntegrationFlow
                                        .from(Http.inboundGateway("/review")
                                                .requestMapping(mapping -> mapping.methods(%s)))
                                        // TODO: Manual review required - set-variable 'id' is a DataWeave expression, kept as literal text: #[attributes.queryParams.id]
                                        .enrichHeaders(h -> h.header("id", "#[attributes.queryParams.id]", true))
                                        // TODO: Manual review required - foreach collection #[payload.items] is not translated: split() iterates over the payload. Mule restores the original payload after foreach, but aggregate() returns the processed items.
                                        .split()
                                        .handle((payload, headers) -> "item")
                                        .aggregate()
                                        // TODO: Manual review required - http:request http:query-params not migrated. http:request URL was built from Mule properties; move environment-specific values to application.properties.
                                        .headerFilter("accept-encoding")
                                        .handle(Http.outboundGateway("http://localhost:9000/submit")
                                                .httpMethod(HttpMethod.POST)
                                                .expectedResponseType(String.class))
                                        .get();
                            }
                        }
                        """.formatted(ALL_METHODS),
                        spec -> spec.path("src/main/java/dev/dashaun/spring/IntegrationConfig.java")
                ),
                text(null, "server.port=8081\n", spec -> spec.path("src/main/resources/application.properties"))
        );
    }
    @Test
    void migratesChoiceToFirstMatchRouter() {
        // Port of Spring Boot Migrator's ChoiceTranslator, with Mule 4 when-expressions translated where simple.
        rewriteRun(
                spec -> spec.recipe(new MigrateMuleToSpringBoot(true)),
                xml(
                        """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <mule xmlns="http://www.mulesoft.org/schema/mule/core"
                              xmlns:http="http://www.mulesoft.org/schema/mule/http">
                            <http:listener-config name="api">
                                <http:listener-connection host="0.0.0.0" port="8081"/>
                            </http:listener-config>
                            <flow name="route-flow">
                                <http:listener config-ref="api" path="/route" allowedMethods="POST"/>
                                <set-variable variableName="mode" value="live"/>
                                <choice>
                                    <when expression="#[payload == 'ping']">
                                        <set-payload value="pong"/>
                                    </when>
                                    <when expression='#[vars.mode != "test"]'>
                                        <logger level="INFO" message="live mode"/>
                                        <flow-ref name="live-handler"/>
                                    </when>
                                    <otherwise>
                                        <logger level="WARN" message="test mode"/>
                                    </otherwise>
                                </choice>
                            </flow>
                            <sub-flow name="live-handler">
                                <set-payload value="live"/>
                            </sub-flow>
                        </mule>
                        """,
                        (String) null,
                        spec -> spec.path("src/main/mule/route.xml")
                ),
                java(null, APPLICATION_JAVA, spec -> spec.path("src/main/java/dev/dashaun/spring/Application.java")),
                java(
                        null,
                        """
                        package dev.dashaun.spring;

                        import org.springframework.context.annotation.Bean;
                        import org.springframework.context.annotation.Configuration;
                        import org.springframework.http.HttpMethod;
                        import org.springframework.integration.dsl.IntegrationFlow;
                        import org.springframework.integration.handler.LoggingHandler;
                        import org.springframework.integration.http.dsl.Http;
                        import org.springframework.messaging.Message;

                        @Configuration
                        public class IntegrationConfig {

                            @Bean
                            public IntegrationFlow routeFlow() {
                                return IntegrationFlow
                                        .from(Http.inboundGateway("/route")
                                                .requestMapping(mapping -> mapping.methods(HttpMethod.POST)))
                                        .enrichHeaders(h -> h.header("mode", "live", true))
                                        .route(Message.class, message -> "ping".equals(message.getPayload()) ? "when-1" : !"test".equals(message.getHeaders().get("mode")) ? "when-2" : "otherwise",
                                                mapping -> mapping
                                                        .resolutionRequired(false)
                                                        .subFlowMapping("when-1", sf -> sf
                                                                .handle((payload, headers) -> "pong"))
                                                        .subFlowMapping("when-2", sf -> sf
                                                                .log(LoggingHandler.Level.INFO, message -> "live mode")
                                                                .gateway("liveHandler.input"))
                                                        .defaultSubFlowMapping(sf -> sf
                                                                .log(LoggingHandler.Level.WARN, message -> "test mode")
                                                                .bridge()))
                                        .get();
                            }

                            @Bean
                            public IntegrationFlow liveHandler() {
                                return flow -> flow
                                        .handle((payload, headers) -> "live");
                            }
                        }
                        """,
                        spec -> spec.path("src/main/java/dev/dashaun/spring/IntegrationConfig.java")
                ),
                text(null, "server.port=8081\n", spec -> spec.path("src/main/resources/application.properties"))
        );
    }

    @Test
    void flagsUntranslatedChoiceConditionsAndNestsRouters() {
        rewriteRun(
                spec -> spec.recipe(new MigrateMuleToSpringBoot(true)),
                xml(
                        """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <mule xmlns="http://www.mulesoft.org/schema/mule/core"
                              xmlns:http="http://www.mulesoft.org/schema/mule/http">
                            <http:listener-config name="api">
                                <http:listener-connection host="0.0.0.0" port="8081"/>
                            </http:listener-config>
                            <flow name="check-flow">
                                <http:listener config-ref="api" path="/check" allowedMethods="GET"/>
                                <choice>
                                    <when expression="#[sizeOf(payload) &gt; 3]">
                                        <choice>
                                            <when expression="#[true]">
                                                <set-payload value="long"/>
                                            </when>
                                        </choice>
                                    </when>
                                </choice>
                            </flow>
                        </mule>
                        """,
                        spec -> spec.path("src/main/mule/check.xml")
                ),
                java(null, APPLICATION_JAVA, spec -> spec.path("src/main/java/dev/dashaun/spring/Application.java")),
                java(
                        null,
                        """
                        package dev.dashaun.spring;

                        import org.springframework.context.annotation.Bean;
                        import org.springframework.context.annotation.Configuration;
                        import org.springframework.http.HttpMethod;
                        import org.springframework.integration.dsl.IntegrationFlow;
                        import org.springframework.integration.http.dsl.Http;
                        import org.springframework.messaging.Message;

                        @Configuration
                        public class IntegrationConfig {

                            @Bean
                            public IntegrationFlow checkFlow() {
                                return IntegrationFlow
                                        .from(Http.inboundGateway("/check")
                                                .requestMapping(mapping -> mapping.methods(HttpMethod.GET)))
                                        // TODO: Manual review required - choice condition #[sizeOf(payload) > 3] is not translated.
                                        .route(Message.class, message -> false ? "when-1" : "otherwise",
                                                mapping -> mapping
                                                        .resolutionRequired(false)
                                                        .subFlowMapping("when-1", sf -> sf
                                                                .route(Message.class, message -> true ? "when-1" : "otherwise",
                                                                        mapping1 -> mapping1
                                                                                .resolutionRequired(false)
                                                                                .subFlowMapping("when-1", sf1 -> sf1
                                                                                        .handle((payload, headers) -> "long"))
                                                                                .defaultOutputToParentFlow()))
                                                        .defaultOutputToParentFlow())
                                        .get();
                            }
                        }
                        """,
                        spec -> spec.path("src/main/java/dev/dashaun/spring/IntegrationConfig.java")
                ),
                text(null, "server.port=8081\n", spec -> spec.path("src/main/resources/application.properties"))
        );
    }
    @Test
    void pipelineRemovesMUnitFromPom() {
        // Mirrors arch-jn/github-actions-mule-cicd-demo: munit-maven-plugin stayed in the pom and failed mvn test.
        ExecutionContext ctx = new InMemoryExecutionContext(t -> {
            throw new AssertionError("Unexpected error during rewrite test", t);
        });
        MavenExecutionContextView.view(ctx)
                .setMavenSettings(new MavenSettings(null, null, null, null, null));

        rewriteRun(
                spec -> spec
                        .executionContext(ctx)
                        .recipeFromResources("dev.dashaun.MuleToSpringBootPipeline"),
                pomXml(
                        """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <project xmlns="http://maven.apache.org/POM/4.0.0">
                            <modelVersion>4.0.0</modelVersion>
                            <groupId>com.mycompany</groupId>
                            <artifactId>cicd-demo</artifactId>
                            <version>1.0.0-SNAPSHOT</version>
                            <packaging>mule-application</packaging>

                            <properties>
                                <app.runtime>4.4.0</app.runtime>
                                <munit.version>2.3.6</munit.version>
                            </properties>

                            <dependencies>
                                <dependency>
                                    <groupId>com.mulesoft.munit</groupId>
                                    <artifactId>munit-runner</artifactId>
                                    <version>2.3.7</version>
                                    <classifier>mule-plugin</classifier>
                                    <scope>test</scope>
                                </dependency>
                                <dependency>
                                    <groupId>org.junit.jupiter</groupId>
                                    <artifactId>junit-jupiter</artifactId>
                                    <version>6.0.3</version>
                                    <scope>test</scope>
                                </dependency>
                            </dependencies>

                            <build>
                                <plugins>
                                    <plugin>
                                        <groupId>com.mulesoft.munit.tools</groupId>
                                        <artifactId>munit-maven-plugin</artifactId>
                                        <version>${munit.version}</version>
                                    </plugin>
                                </plugins>
                            </build>

                            <repositories>
                                <repository>
                                    <id>mulesoft-releases</id>
                                    <url>https://repository.mulesoft.org/releases/</url>
                                </repository>
                            </repositories>
                        </project>
                        """,
                        spec -> spec.after(after -> {
                            assertThat(after)
                                    .doesNotContain("com.mulesoft")
                                    .doesNotContain("munit")
                                    .contains("<artifactId>junit-jupiter</artifactId>")
                                    .contains("<artifactId>spring-boot-maven-plugin</artifactId>");
                            return after;
                        })
                )
        );
    }

    @Test
    void pipelineRemovesConnectorsAndExchangeAssetsByClassifier() {
        // Mirrors rhoegg/anypoint-race-api: Exchange assets use an organization ID as groupId, and enterprise
        // connectors need Anypoint credentials, so this pom is parsed as plain XML.
        rewriteRun(
                spec -> spec.recipeFromResources("dev.dashaun.MuleToSpringBootPipeline"),
                xml(
                        """
                        <project>
                            <dependencies>
                                <dependency>
                                    <groupId>com.mulesoft.connectors</groupId>
                                    <artifactId>mule-salesforce-connector</artifactId>
                                    <version>10.15.5</version>
                                    <classifier>mule-plugin</classifier>
                                </dependency>
                                <dependency>
                                    <groupId>ae6d7954-6fc2-4f3e-8777-80ff8aabd859</groupId>
                                    <artifactId>race-api</artifactId>
                                    <version>4.0.11</version>
                                    <classifier>raml</classifier>
                                    <type>zip</type>
                                </dependency>
                                <dependency>
                                    <groupId>ae6d7954-6fc2-4f3e-8777-80ff8aabd859</groupId>
                                    <artifactId>tickets-api</artifactId>
                                    <version>1.0.0</version>
                                    <classifier>oas</classifier>
                                    <type>zip</type>
                                </dependency>
                                <dependency>
                                    <groupId>org.junit.jupiter</groupId>
                                    <artifactId>junit-jupiter</artifactId>
                                    <version>6.0.3</version>
                                </dependency>
                            </dependencies>
                        </project>
                        """,
                        """
                        <project>
                            <dependencies>
                                <dependency>
                                    <groupId>org.junit.jupiter</groupId>
                                    <artifactId>junit-jupiter</artifactId>
                                    <version>6.0.3</version>
                                </dependency>
                            </dependencies>
                        </project>
                        """,
                        spec -> spec.path("pom.xml")
                )
        );
    }
    @Test
    void keepsPayloadWhenLoggerEndsTheFlow() {
        // Mirrors mulesoft-developers/secure-properties-before-deployment: set-payload followed by a logger.
        rewriteRun(
                spec -> spec.recipe(new MigrateMuleToSpringBoot(true)),
                xml(
                        """
                        <?xml version="1.0" encoding="UTF-8"?>
                        <mule xmlns="http://www.mulesoft.org/schema/mule/core"
                              xmlns:http="http://www.mulesoft.org/schema/mule/http">
                            <http:listener-config name="api">
                                <http:listener-connection host="0.0.0.0" port="8081"/>
                            </http:listener-config>
                            <flow name="hello-flow">
                                <http:listener config-ref="api" path="/hello" allowedMethods="GET"/>
                                <set-payload value="Hello Mule"/>
                                <logger level="INFO" message="done"/>
                            </flow>
                        </mule>
                        """,
                        (String) null,
                        spec -> spec.path("src/main/mule/hello.xml")
                ),
                java(null, APPLICATION_JAVA, spec -> spec.path("src/main/java/dev/dashaun/spring/Application.java")),
                java(
                        null,
                        """
                        package dev.dashaun.spring;

                        import org.springframework.context.annotation.Bean;
                        import org.springframework.context.annotation.Configuration;
                        import org.springframework.http.HttpMethod;
                        import org.springframework.integration.dsl.IntegrationFlow;
                        import org.springframework.integration.handler.LoggingHandler;
                        import org.springframework.integration.http.dsl.Http;

                        @Configuration
                        public class IntegrationConfig {

                            @Bean
                            public IntegrationFlow helloFlow() {
                                return IntegrationFlow
                                        .from(Http.inboundGateway("/hello")
                                                .requestMapping(mapping -> mapping.methods(HttpMethod.GET)))
                                        .handle((payload, headers) -> "Hello Mule")
                                        .log(LoggingHandler.Level.INFO, message -> "done")
                                        .bridge()
                                        .get();
                            }
                        }
                        """,
                        spec -> spec.path("src/main/java/dev/dashaun/spring/IntegrationConfig.java")
                ),
                text(null, "server.port=8081\n", spec -> spec.path("src/main/resources/application.properties"))
        );
    }
    @Test
    void flagsPomPropertiesThatOverrideSpringBootManagedVersions() {
        // Mirrors mulesoft-catalyst/mulesoft-net-tools: slf4j.version=1.7.36 downgraded SLF4J under Spring Boot 4
        // and the application failed at startup.
        rewriteRun(
                spec -> spec.recipe(new FlagSpringBootManagedVersionOverrides()),
                xml(
                        """
                        <project>
                            <properties>
                                <app.name>net-tools</app.name>
                                <slf4j.version>1.7.36</slf4j.version>
                                <spring-security.version>5.8.13</spring-security.version>
                            </properties>
                        </project>
                        """,
                        """
                        <project>
                            <properties>
                                <app.name>net-tools</app.name>
                                <!-- TODO: Manual review required - this property overrides the slf4j.version that Spring Boot 4.1.3 manages. Remove it unless this version is required. -->
                                <slf4j.version>1.7.36</slf4j.version>
                                <!-- TODO: Manual review required - this property overrides the spring-security.version that Spring Boot 4.1.3 manages. Remove it unless this version is required. -->
                                <spring-security.version>5.8.13</spring-security.version>
                            </properties>
                        </project>
                        """,
                        spec -> spec.path("pom.xml")
                )
        );
    }
}
