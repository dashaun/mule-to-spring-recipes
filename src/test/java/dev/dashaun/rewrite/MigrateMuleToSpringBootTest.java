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
                        public class HelloApplication {

                            public static void main(String[] args) {
                                SpringApplication.run(HelloApplication.class, args);
                            }
                        }
                        """,
                        spec -> spec.path("src/main/java/dev/dashaun/spring/HelloApplication.java")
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
                        public class HelloIntegrationConfig {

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
                        spec -> spec.path("src/main/java/dev/dashaun/spring/HelloIntegrationConfig.java")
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
                        public class HelloApplication {

                            public static void main(String[] args) {
                                SpringApplication.run(HelloApplication.class, args);
                            }
                        }
                        """,
                        spec -> spec.path("src/main/java/dev/dashaun/spring/HelloApplication.java")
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
                        public class HelloIntegrationConfig {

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
                        spec -> spec.path("src/main/java/dev/dashaun/spring/HelloIntegrationConfig.java")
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
                        public class HelloApplication {

                            public static void main(String[] args) {
                                SpringApplication.run(HelloApplication.class, args);
                            }
                        }
                        """,
                        spec -> spec.path("src/main/java/dev/dashaun/spring/HelloApplication.java")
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
                        public class HelloIntegrationConfig {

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
                        spec -> spec.path("src/main/java/dev/dashaun/spring/HelloIntegrationConfig.java")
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
                        public class HelloApplication {

                            public static void main(String[] args) {
                                SpringApplication.run(HelloApplication.class, args);
                            }
                        }
                        """,
                        spec -> spec.path("src/main/java/dev/dashaun/spring/HelloApplication.java")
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
                        public class HelloIntegrationConfig {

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
                        spec -> spec.path("src/main/java/dev/dashaun/spring/HelloIntegrationConfig.java")
                ),
                text(
                        null,
                        "server.port=8081\n",
                        spec -> spec.path("src/main/resources/application.properties")
                )
        );
    }
}
