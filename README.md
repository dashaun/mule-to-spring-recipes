# Migrate MuleSoft Mule 4 to Spring Boot with OpenRewrite

[![License](https://img.shields.io/badge/License-Apache%202.0-blue)](LICENSE)
[![OpenRewrite](https://img.shields.io/badge/OpenRewrite-8.131.1-0066CC)](https://docs.openrewrite.org/)
[![Spring Boot](https://img.shields.io/badge/Target-Spring%20Boot%204.1.3-6DB33F?logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![Spring Integration](https://img.shields.io/badge/Spring%20Integration-7.1.3%20DSL-6DB33F?logo=spring&logoColor=white)](https://spring.io/projects/spring-integration)
[![Java](https://img.shields.io/badge/Java-17%2B-ED8B00?logo=openjdk&logoColor=white)](https://bell-sw.com/)
[![Maven](https://img.shields.io/badge/Maven-3.9.16-C71A36?logo=apachemaven&logoColor=white)](https://maven.apache.org/)

**The short version:** `mule-to-spring-recipes` is an open source set of OpenRewrite recipes that converts a MuleSoft Mule 4 HTTP application into a Spring Boot 4 application built on Spring Integration. Run one recipe, `dev.dashaun.MuleToSpringBootPipeline`, and it rewrites the `pom.xml`, turns each Mule flow into a Java `IntegrationFlow` bean, and deletes the Mule XML. Any DataWeave it cannot translate is kept as comments with a `TODO` so a developer can finish it by hand.

The [OpenRewrite](https://docs.openrewrite.org/) recipes target Mule 4 projects with `mule-application` packaging and produce a standalone **Spring Boot 4.1.3** application on the **Spring Integration Java DSL**, with zero MuleSoft dependencies or legacy XML files left behind. Run them standalone with `rewrite-maven-plugin`, or automatically through **Tanzu Spring Application Advisor** using custom upgrade mappings. For a ready-to-migrate companion application with Testcontainers E2E contract tests, see [dashaun/mulesoft-example](https://github.com/dashaun/mulesoft-example).

```mermaid
flowchart LR
    Mule["Mule 4 Project (pom.xml + src/main/mule)"] --> Pipeline["dev.dashaun.MuleToSpringBootPipeline"]
    Pipeline --> Pom["Rewrite pom.xml (Spring Boot 4.1.3 + Integration)"]
    Pipeline --> Scan["MigrateMuleToSpringBoot (ScanningRecipe)"]
    Pipeline --> Clean["Delete Legacy Mule Files"]
    Scan --> Boot["Standalone Spring Boot App (IntegrationFlow DSL)"]
    Pom --> Boot
    Clean --> Boot
```

## Which OpenRewrite recipes are included?

| Recipe | Type | Purpose |
| :--- | :--- | :--- |
| `dev.dashaun.MuleToSpringBootPipeline` | Declarative composite (`YAML`) | Full end-to-end migration pipeline: rewrites `pom.xml`, generates Spring Boot + Spring Integration Java DSL sources, and removes legacy Mule files. |
| `dev.dashaun.rewrite.MigrateMuleToSpringBoot` | `ScanningRecipe` (`Java`) | Scans Mule 4 XML files and `pom.xml` (`<groupId>`) to generate `HelloApplication.java`, `HelloIntegrationConfig.java`, and `application.properties`. |

### Maven repository and coordinates

Releases are published to a public Google Cloud Artifact Registry Maven repository (no authentication required for read access):

- **Repository URL**: `https://us-central1-maven.pkg.dev/dashaun-dev/maven-public`
- **Coordinates**: `dev.dashaun:mule-to-spring-recipes:0.1.0`

Add the repository to your `pom.xml` (or an active profile in `~/.m2/settings.xml` when running `rewrite-maven-plugin` or Application Advisor):

```xml
<repositories>
    <repository>
        <id>dashaun-dev-maven-public</id>
        <name>DaShaun Public Maven Repository</name>
        <url>https://us-central1-maven.pkg.dev/dashaun-dev/maven-public</url>
    </repository>
</repositories>

<dependency>
    <groupId>dev.dashaun</groupId>
    <artifactId>mule-to-spring-recipes</artifactId>
    <version>0.1.0</version>
</dependency>
```

For Gradle builds:

```groovy
repositories {
    mavenCentral()
    maven { url = uri("https://us-central1-maven.pkg.dev/dashaun-dev/maven-public") }
}
```

## What does a migrated Mule flow look like in Spring?

### Before: Mule 4 flow (`src/main/mule/hello-api.xml`)

```xml
<http:listener-config name="HTTP_Listener_config">
    <http:listener-connection host="0.0.0.0" port="8081"/>
</http:listener-config>

<flow name="hello-flow">
    <http:listener config-ref="HTTP_Listener_config" path="/hello" allowedMethods="GET"/>
    <logger level="INFO" message="Received request for /hello"/>
    <set-payload value='{"message": "Hello from MuleSoft!"}' mimeType="application/json"/>
</flow>
```

### After: Spring Integration Java DSL (`HelloIntegrationConfig.java`)

```java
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
```

Alongside `HelloIntegrationConfig.java`, the pipeline generates:

- `HelloApplication.java` (`@SpringBootApplication`) under `<groupId>.spring` (defaulting to `dev.dashaun.spring`)
- `src/main/resources/application.properties` setting `server.port=<extracted-port>`
- A clean `pom.xml` inheriting `org.springframework.boot:spring-boot-starter-parent:4.1.3` with `spring-boot-starter-web`, `spring-boot-starter-integration`, `spring-integration-http`, and `spring-boot-maven-plugin`, with all `org.mule.*` dependencies, plugins, properties, repositories, and `mule-application` packaging removed

### How are Mule 4 elements mapped to Spring?

| Mule 4 element | Generated Spring target |
| :--- | :--- |
| `<http:listener-config>` / `<http:listener-connection port="..."/>` | `server.port=<port>` in `application.properties` |
| `<flow name="hello-flow">` | `@Bean public IntegrationFlow helloFlow()` |
| `<http:listener path="/hello" allowedMethods="GET"/>` | `Http.inboundGateway("/hello").requestMapping(m -> m.methods(HttpMethod.GET))` |
| `<logger level="INFO" message="..."/>` | `.log(LoggingHandler.Level.INFO, message -> "...")` |
| `<set-payload>` or static `<ee:transform>` JSON object | `.handle((payload, headers) -> Map.of(...))` |
| Complex DataWeave (`map`, `filter`, `payload.`, functions, nested transforms) | `.handle(...)` stub with `// TODO: Manual review required` and original DataWeave lines preserved as comments |
| `src/main/mule/**` and `mule-artifact.json` | Deleted automatically via `org.openrewrite.DeleteSourceFiles` |

## How do I migrate a Mule 4 project to Spring Boot?

### 1. Run standalone with the OpenRewrite Maven plugin

From the root of a Mule 4 Maven project (use JDK 17 when `mule-maven-plugin` runs during the forked `process-test-classes` phase):

```bash
./mvnw org.openrewrite.maven:rewrite-maven-plugin:6.89.0:run \
  -Drewrite.activeRecipes=dev.dashaun.MuleToSpringBootPipeline \
  -Drewrite.recipeArtifactCoordinates=dev.dashaun:mule-to-spring-recipes:0.1.0
```

### 2. Run through Tanzu Spring Application Advisor

To trigger this migration automatically whenever Application Advisor discovers `org.mule.connectors:mule-http-connector:1.10.x`:

1. **Project mapping** (`mappings/mule-http-connector.json`):
   ```json
   "1.10.x": {
     "recipes": [
       {
         "name": "dev.dashaun.MuleToSpringBootPipeline"
       }
     ],
     "nextRewrite": {
       "project": "spring-boot",
       "version": "4.1.x"
     }
   }
   ```

2. **Rewrite artifact registration** (`alt/mule-rewrite-artifacts.json`):
   ```json
   {
     "rewriteArtifacts": [
       {
         "coordinates": "dev.dashaun:mule-to-spring-recipes:0.1.0",
         "minimalJavaVersion": "17"
       }
     ],
     "projects": []
   }
   ```

3. **Environment variables** (for example in `.envrc`):
   ```bash
   export SPRING_ADVISOR_MAPPING_CUSTOM_0_FILEPATH="/path/to/advisor-mappings/mappings/"
   export SPRING_ADVISOR_MAPPING_CUSTOM_0_MERGE_STRATEGY=OVERRIDE
   export SPRING_ADVISOR_MAPPING_CUSTOM_1_FILEPATH="/path/to/advisor-mappings/alt/"
   ```

4. **Preview and apply the upgrade plan**:
   ```bash
   ./mvnw tanzu-spring:advisor -Dcommand="upgrade-plan get"
   ./mvnw tanzu-spring:advisor -Dcommand="upgrade-plan apply --squash=3"
   ```

## FAQ

### Can OpenRewrite migrate MuleSoft applications to Spring Boot?

Yes, for Mule 4 HTTP applications. OpenRewrite has no built-in MuleSoft recipes, so this project supplies them. The `dev.dashaun.MuleToSpringBootPipeline` recipe converts HTTP listener flows, loggers, `set-payload`, and static `ee:transform` payloads into Spring Integration Java DSL, and rewrites the Maven build to use the Spring Boot 4.1.3 parent.

### Which Mule 4 components are supported today?

The recipe handles `http:listener-config`, `http:listener` (path and allowed methods), the first `logger` in each flow, `set-payload`, and `ee:transform` with a static JSON payload. Other connectors and processors, such as Database, `choice`, or `foreach`, are not translated yet, so review the generated `IntegrationFlow` beans against the original flows before you delete the Mule project.

### What happens to DataWeave transformations?

Static JSON objects become a `Map.of(...)` returned from `.handle(...)`. DataWeave that uses `map`, `filter`, `payload.` references, functions, or nested transforms is not converted. The recipe generates a `.handle(...)` stub marked `// TODO: Manual review required` and keeps the original DataWeave lines as comments next to it.

### Do I need MuleSoft Anypoint or Tanzu Spring Application Advisor to run it?

Neither is required. The recipes run with the open source `rewrite-maven-plugin` against any Mule 4 Maven project. Tanzu Spring Application Advisor is optional and lets the migration run as part of an upgrade plan when Advisor finds `mule-http-connector` 1.10.x.

### Why Spring Integration instead of plain Spring MVC controllers?

Spring Integration keeps the message-flow model that Mule developers already know: an inbound endpoint, a chain of processors, and a payload. Each Mule `<flow>` maps to one `IntegrationFlow` bean, which keeps the migrated code easy to compare with the original XML.

## Build and test

Requires Java 17 or later. Maven is provided via the Maven Wrapper (`./mvnw`).

```bash
./mvnw clean install
```

This runs the JUnit 5 `RewriteTest` suite in [`MigrateMuleToSpringBootTest.java`](src/test/java/dev/dashaun/rewrite/MigrateMuleToSpringBootTest.java) (covering `<ee:transform>`, `<set-payload>`, complex DataWeave `// TODO` generation, and the full composite `pom.xml` + file cleanup pipeline) and installs `dev.dashaun:mule-to-spring-recipes:0.1.0` to your local Maven repository. See [`CONTRIBUTING.md`](CONTRIBUTING.md#releasing) for the release and Artifact Registry publishing steps.

> OpenRewrite `8.131.x` and `rewrite-maven-plugin:6.89.0` are published through the Code Genome Maven repository (`https://artifacts.codegenomeproject.org/maven`).

## Project structure

```text
mule-to-spring-recipes/
├── .mvn/wrapper/                                     # Maven Wrapper (Maven 3.9.16)
├── mvnw / mvnw.cmd                                   # Maven Wrapper scripts
├── pom.xml                                           # OpenRewrite 8.131.1 recipe module
└── src/
    ├── main/
    │   ├── java/dev/dashaun/rewrite/
    │   │   └── MigrateMuleToSpringBoot.java          # ScanningRecipe for Mule 4 XML -> IntegrationFlow DSL
    │   └── resources/META-INF/rewrite/
    │       └── mule-to-spring.yml                    # Declarative dev.dashaun.MuleToSpringBootPipeline
    └── test/java/dev/dashaun/rewrite/
        └── MigrateMuleToSpringBootTest.java          # JUnit 5 RewriteTest suite
```

## License

Released under the [Apache License, Version 2.0](LICENSE).
