# mule-to-spring-recipes

[![OpenRewrite](https://img.shields.io/badge/OpenRewrite-8.131.1-0066CC)](https://docs.openrewrite.org/)
[![Spring Boot](https://img.shields.io/badge/Target-Spring%20Boot%204.1.3-6DB33F?logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![Spring Integration](https://img.shields.io/badge/Spring%20Integration-7.1.3%20DSL-6DB33F?logo=spring&logoColor=white)](https://spring.io/projects/spring-integration)
[![Java](https://img.shields.io/badge/Java-17%2B-ED8B00?logo=openjdk&logoColor=white)](https://bell-sw.com/)
[![Maven](https://img.shields.io/badge/Maven-3.9.16-C71A36?logo=apachemaven&logoColor=white)](https://maven.apache.org/)

Custom [OpenRewrite](https://docs.openrewrite.org/) recipes that migrate Mule 4 HTTP applications (`packaging: mule-application`) into standalone **Spring Boot 4.1.3** applications powered by the **Spring Integration Java DSL**, leaving zero MuleSoft dependencies or legacy XML files behind.

Designed to run standalone with `rewrite-maven-plugin` or automatically through **Tanzu Spring Application Advisor** using custom upgrade mappings. For a ready-to-migrate companion application with Testcontainers E2E contract tests, see [dashaun/mulesoft-example](https://github.com/dashaun/mulesoft-example).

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

## Recipe Catalog

| Recipe | Type | Purpose |
| :--- | :--- | :--- |
| `dev.dashaun.MuleToSpringBootPipeline` | Declarative composite (`YAML`) | Full end-to-end migration pipeline: rewrites `pom.xml`, generates Spring Boot + Spring Integration Java DSL sources, and removes legacy Mule files. |
| `dev.dashaun.rewrite.MigrateMuleToSpringBoot` | `ScanningRecipe` (`Java`) | Scans Mule 4 XML files and `pom.xml` (`<groupId>`) to generate `HelloApplication.java`, `HelloIntegrationConfig.java`, and `application.properties`. |

### Maven Coordinates

Releases are published to Google Cloud Artifact Registry (`https://us-central1-maven.pkg.dev/dashaun-dev/maven-public`):

```xml
<repositories>
    <repository>
        <id>dashaun-dev-maven-public</id>
        <url>https://us-central1-maven.pkg.dev/dashaun-dev/maven-public</url>
    </repository>
</repositories>

<dependency>
    <groupId>dev.dashaun</groupId>
    <artifactId>mule-to-spring-recipes</artifactId>
    <version>0.1.0</version>
</dependency>
```

## Before and After

### Before: Mule 4 Flow (`src/main/mule/hello-api.xml`)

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

### Mapping Rules

| Mule 4 Element | Generated Spring Target |
| :--- | :--- |
| `<http:listener-config>` / `<http:listener-connection port="..."/>` | `server.port=<port>` in `application.properties` |
| `<flow name="hello-flow">` | `@Bean public IntegrationFlow helloFlow()` |
| `<http:listener path="/hello" allowedMethods="GET"/>` | `Http.inboundGateway("/hello").requestMapping(m -> m.methods(HttpMethod.GET))` |
| `<logger level="INFO" message="..."/>` | `.log(LoggingHandler.Level.INFO, message -> "...")` |
| `<set-payload>` or static `<ee:transform>` JSON object | `.handle((payload, headers) -> Map.of(...))` |
| Complex DataWeave (`map`, `filter`, `payload.`, functions, nested transforms) | `.handle(...)` stub with `// TODO: Manual review required` and original DataWeave lines preserved as comments |
| `src/main/mule/**` and `mule-artifact.json` | Deleted automatically via `org.openrewrite.DeleteSourceFiles` |

## Build and Test

Requires Java 17 or later. Maven is provided via the Maven Wrapper (`./mvnw`).

```bash
./mvnw clean install
```

This runs the JUnit 5 `RewriteTest` suite in [`MigrateMuleToSpringBootTest.java`](src/test/java/dev/dashaun/rewrite/MigrateMuleToSpringBootTest.java) (covering `<ee:transform>`, `<set-payload>`, complex DataWeave `// TODO` generation, and the full composite `pom.xml` + file cleanup pipeline) and installs `dev.dashaun:mule-to-spring-recipes:0.1.0` to your local Maven repository. See [`CONTRIBUTING.md`](CONTRIBUTING.md#releasing) for the release and Artifact Registry publishing steps.

> OpenRewrite `8.131.x` and `rewrite-maven-plugin:6.89.0` are published through the Code Genome Maven repository (`https://artifacts.codegenomeproject.org/maven`).

## Usage

### 1. Run Standalone with OpenRewrite Maven Plugin

From the root of a Mule 4 Maven project (use JDK 17 when `mule-maven-plugin` runs during the forked `process-test-classes` phase):

```bash
./mvnw org.openrewrite.maven:rewrite-maven-plugin:6.89.0:run \
  -Drewrite.activeRecipes=dev.dashaun.MuleToSpringBootPipeline \
  -Drewrite.recipeArtifactCoordinates=dev.dashaun:mule-to-spring-recipes:0.1.0
```

### 2. Configure with Tanzu Spring Application Advisor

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

## Project Structure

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
