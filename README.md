# Migrate MuleSoft Mule 4 to Spring Boot with OpenRewrite

[![License](https://img.shields.io/badge/License-Apache%202.0-blue)](LICENSE)
[![OpenRewrite](https://img.shields.io/badge/OpenRewrite-8.131.1-0066CC)](https://docs.openrewrite.org/)
[![Spring Boot](https://img.shields.io/badge/Target-Spring%20Boot%204.1.3-6DB33F?logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![Spring Integration](https://img.shields.io/badge/Spring%20Integration-7.1.3%20DSL-6DB33F?logo=spring&logoColor=white)](https://spring.io/projects/spring-integration)
[![Java](https://img.shields.io/badge/Java-17%2B-ED8B00?logo=openjdk&logoColor=white)](https://bell-sw.com/)
[![Maven](https://img.shields.io/badge/Maven-3.9.16-C71A36?logo=apachemaven&logoColor=white)](https://maven.apache.org/)

> **Project status:** I'm not planning to maintain this repository. It was built for a customer engagement about continuous remediation and continuous migration, and it stays here as a reference. Fork it and adapt it for your own migration. See [Project status and maintenance](#project-status-and-maintenance).

**Read the story:** [MuleSoft to Spring Boot with OpenRewrite, and When to Stop](https://dashaun.com/posts/mulesoft-to-spring-boot-openrewrite/) covers why these recipes exist, how they were tested on public Mule 4 repositories, and the companion [mulesoft-example](https://github.com/dashaun/mulesoft-example) contract tests.

**The short version:** `mule-to-spring-recipes` is an open source set of OpenRewrite recipes that converts a MuleSoft Mule 4 HTTP application into a Spring Boot 4 application built on Spring Integration. Run one recipe, `dev.dashaun.MuleToSpringBootPipeline`, and it rewrites the `pom.xml`, turns each Mule flow into a Java `IntegrationFlow` bean, and deletes the Mule XML once every flow has migrated. Anything it cannot translate gets a `TODO`, and the original Mule XML stays in place so a developer can finish the work by hand.

The [OpenRewrite](https://docs.openrewrite.org/) recipes target Mule 4 projects with `mule-application` packaging and produce a standalone **Spring Boot 4.1.3** application on the **Spring Integration Java DSL**, with zero MuleSoft dependencies left behind. Run them standalone with `rewrite-maven-plugin`, or automatically through **Tanzu Spring Application Advisor** using custom upgrade mappings. For a ready-to-migrate companion application with Testcontainers E2E contract tests, see [dashaun/mulesoft-example](https://github.com/dashaun/mulesoft-example).

```mermaid
flowchart LR
    Mule["Mule 4 Project (pom.xml + src/main/mule)"] --> Pipeline["dev.dashaun.MuleToSpringBootPipeline"]
    Pipeline --> Pom["Rewrite pom.xml (Spring Boot 4.1.3 + Integration)"]
    Pipeline --> Scan["MigrateMuleToSpringBoot (ScanningRecipe)"]
    Scan --> Clean["Delete Mule files (only when every flow migrated)"]
    Scan --> Boot["Standalone Spring Boot App (IntegrationFlow DSL)"]
    Pom --> Boot
    Clean --> Boot
```

## Which OpenRewrite recipes are included?

| Recipe | Type | Purpose |
| :--- | :--- | :--- |
| `dev.dashaun.MuleToSpringBootPipeline` | Declarative composite (`YAML`) | Full end-to-end migration pipeline: rewrites `pom.xml`, generates Spring Boot + Spring Integration Java DSL sources, and removes legacy Mule files when every flow migrated. |
| `dev.dashaun.rewrite.MigrateMuleToSpringBoot` | `ScanningRecipe` (`Java`) | Scans `src/main/mule` XML, `pom.xml` (`<groupId>`), and `src/main/resources` property files to generate `<ArtifactId>Application.java`, `<ArtifactId>IntegrationConfig.java`, and `application.properties`. Option `deleteMigratedMuleFiles` (default `false`) deletes the Mule files only when no flow needs manual review. |
| `dev.dashaun.rewrite.FlagSpringBootManagedVersionOverrides` | `Recipe` (`Java`) | Adds a manual-review comment above each `pom.xml` property that overrides a version Spring Boot 4.1.3 manages, such as `slf4j.version` or `spring-security.version`. The value is left unchanged. |

### Maven repository and coordinates

Releases are published to a public Google Cloud Artifact Registry Maven repository (no authentication required for read access):

- **Repository URL**: `https://us-central1-maven.pkg.dev/dashaun-dev/maven-public`
- **Coordinates**: `dev.dashaun:mule-to-spring-recipes:0.2.0`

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
    <version>0.2.0</version>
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

### After: Spring Integration Java DSL (`MulesoftExampleIntegrationConfig.java`)

```java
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
```

Class names come from the Maven `artifactId`, so `mulesoft-example` becomes `MulesoftExample*` (without a `pom.xml`, the classes are `Application` and `IntegrationConfig`). Alongside `MulesoftExampleIntegrationConfig.java`, the pipeline generates:

- `MulesoftExampleApplication.java` (`@SpringBootApplication`) under `<groupId>.spring` (defaulting to `dev.dashaun.spring`)
- `src/main/resources/application.properties` setting `server.port=<extracted-port>`
- A clean `pom.xml` inheriting `org.springframework.boot:spring-boot-starter-parent:4.1.3` with `spring-boot-starter-web`, `spring-boot-starter-integration`, `spring-integration-http`, and `spring-boot-maven-plugin`, with all `org.mule.*` and `com.mulesoft.*` dependencies and plugins (including MUnit and connectors), Anypoint Exchange assets (matched by their `mule-plugin`, `raml`, `raml-fragment` or `oas` classifier), Mule properties, repositories, and `mule-application` packaging removed

### How are Mule 4 elements mapped to Spring?

| Mule 4 element | Generated Spring target |
| :--- | :--- |
| `<http:listener-config>` / `<http:listener-connection port="..."/>` | `server.port=<port>` in `application.properties` |
| `port="${http.listener.port}"` placeholder | `server.port=${http.listener.port:<value>}`, with the value read from the project's `.properties` or `.yaml` files |
| `<flow name="hello-flow">` | `@Bean public IntegrationFlow helloFlow()` |
| `<http:listener path="/hello" allowedMethods="GET"/>` | `Http.inboundGateway("/hello").requestMapping(m -> m.methods(HttpMethod.GET))` |
| `<http:listener>` without `allowedMethods` | Every method except `TRACE`, matching the Mule default |
| `<http:listener-config basePath="/api">` with `path="/orders"` | `Http.inboundGateway("/api/orders")` |
| `<logger level="INFO" message="..."/>` | `.log(LoggingHandler.Level.INFO, message -> "...")`, one per logger, in flow order |
| `<logger message="Final #[payload]"/>` | `.log(LoggingHandler.Level.INFO, message -> "Final " + message.getPayload())`. Other `#[...]` expressions stay as literal text with a `TODO`. |
| `<set-payload value="Hello"/>` or a DataWeave string such as `"Hello"` | `.handle((payload, headers) -> "Hello")` |
| `<set-payload>` or static `<ee:transform>` JSON object | `.handle((payload, headers) -> Map.of(...))` |
| Complex DataWeave (`map`, `filter`, `payload.`, functions, nested transforms) | `.handle(...)` stub with `// TODO: Manual review required` and original DataWeave lines preserved as comments |
| `<set-variable variableName="id" value="..."/>` | `.enrichHeaders(h -> h.header("id", "...", true))`; `#[payload]` uses `headerFunction`, and other expressions get a `TODO` |
| `<flow-ref name="fetch-orders"/>` | `.gateway("fetchOrders.input")`, calling the generated `fetchOrders` bean |
| `<sub-flow>`, or a `<flow>` with no source (such as APIkit-routed flows) | `@Bean public IntegrationFlow fetchOrders() { return flow -> flow...; }` |
| `<http:request>` with `<http:request-config>` | `.handle(Http.outboundGateway("https://host/basePath/path").httpMethod(...).expectedResponseType(String.class))`; headers, query params, URI params and body get a `TODO` |
| `<foreach>` | `.split()` ... `.aggregate()`; a custom `collection`, or steps that change the payload, get a `TODO` because Mule restores the original payload after `foreach` |
| `<choice>` with `<when expression="#[payload == 'a']">` and `<otherwise>` | `.route(Message.class, message -> "a".equals(message.getPayload()) ? "when-1" : "otherwise", mapping -> mapping.subFlowMapping(...).defaultSubFlowMapping(...))`, keeping first-match order. Conditions comparing `payload` or `vars.*` to a string are translated; others get a `TODO`. |
| Any other element (`apikit:router`, `error-handler`, `scatter-gather`, connectors) | `.handle(...)` stub with a `TODO` naming the elements, which throws `UnsupportedOperationException` until someone migrates it |
| Flows that start from another source (`scheduler`, file, JMS, Kafka, or VM listeners) | Listed in a `TODO` comment on the generated `*IntegrationConfig` class |
| A `pom.xml` property such as `<slf4j.version>1.7.36</slf4j.version>` | Kept, with a `TODO: Manual review required` comment, because it overrides the version Spring Boot manages and can break startup |
| `src/main/mule/**` and `mule-artifact.json` | Deleted only when every flow migrated with no `TODO`, otherwise kept for manual migration. Build output such as `target/` is never scanned. |

## How do I migrate a Mule 4 project to Spring Boot?

### 1. Run standalone with the OpenRewrite Maven plugin

From the root of a Mule 4 Maven project (use JDK 17 when `mule-maven-plugin` runs during the forked `process-test-classes` phase):

```bash
./mvnw org.openrewrite.maven:rewrite-maven-plugin:6.89.0:run \
  -Drewrite.activeRecipes=dev.dashaun.MuleToSpringBootPipeline \
  -Drewrite.recipeArtifactCoordinates=dev.dashaun:mule-to-spring-recipes:0.2.0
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
         "coordinates": "dev.dashaun:mule-to-spring-recipes:0.2.0",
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

The recipe handles `http:listener-config` (including `${...}` port placeholders and `basePath`), `http:listener` (path and allowed methods), `logger` (with `#[payload]`), `set-payload`, `ee:transform` with a static string or JSON payload, `set-variable`, `flow-ref` with `sub-flow`, `http:request`, `foreach`, and `choice`. Other connectors and processors, such as APIkit routing, Database, `scatter-gather`, or `error-handler`, are not translated yet. When a flow uses one of them, the generated endpoint throws `UnsupportedOperationException` with a `TODO`, and the pipeline keeps every Mule file so no flow logic is lost.

### What happens to DataWeave transformations?

Static strings are returned as they are, and static JSON objects become a `Map.of(...)` returned from `.handle(...)`. DataWeave that uses `map`, `filter`, `payload.` references, functions, or nested transforms is not converted. The recipe generates a `.handle(...)` stub marked `// TODO: Manual review required` and keeps the original DataWeave lines as comments next to it. The Mule XML stays in place until every flow has migrated.

### Do I need MuleSoft Anypoint or Tanzu Spring Application Advisor to run it?

Neither is required. The recipes run with the open source `rewrite-maven-plugin` against any Mule 4 Maven project. Tanzu Spring Application Advisor is optional and lets the migration run as part of an upgrade plan when Advisor finds `mule-http-connector` 1.10.x.

### Is this repository maintained?

No. It was built for a customer engagement and is shared as a reference, so issues and pull requests may go unanswered. Fork it if you want to build on it. See [Project status and maintenance](#project-status-and-maintenance).

### Why Spring Integration instead of plain Spring MVC controllers?

Spring Integration keeps the message-flow model that Mule developers already know: an inbound endpoint, a chain of processors, and a payload. Each Mule `<flow>` maps to one `IntegrationFlow` bean, which keeps the migrated code easy to compare with the original XML.

## Project status and maintenance

I'm not planning to maintain this repository. I built it for a customer engagement, as part of a discussion about continuous remediation and continuous migration, where applications stay current because automated recipes run against them again and again instead of each upgrade or platform move becoming a one-time project. Issues and pull requests may go unanswered, and no releases are planned beyond the ones already published. If the recipes are useful to you, fork the repository and make it your own.

I've used Spring Boot Migrator with customers. Focused OpenRewrite recipes, run through `rewrite-maven-plugin` or Tanzu Spring Application Advisor, are a better way to do this kind of transforming migration at scale: the same recipes run across every repository in a portfolio, and they can run again whenever the source changes. Once the first recipes worked, I kept adding translators for `flow-ref`, `http:request`, `set-variable`, `foreach` and `choice` because it was fun and each one was easy to add.

I validated the recipes against several public Mule 4 repositories on GitHub, in addition to the companion example, by migrating, building and starting each application. That is the same thing I recommend to customers on this journey: test your recipes against a broad set of real repositories, beyond the sample you wrote them for.

### Can this approach work for frameworks other than MuleSoft?

Yes. MuleSoft is the example here. The same structure (a scanning recipe that reads the old framework's configuration and generates Spring code, plus declarative recipes that rewrite the build) works for moving off other third-party open source frameworks, or off a company's own internal libraries and frameworks. Internal frameworks are often good candidates, because the team that owns them already knows every pattern the recipes need to handle.

## Related projects

[Spring Boot Migrator](https://github.com/spring-projects-experimental/spring-boot-migrator) is an experimental Spring project for automated migrations to Spring Boot that uses OpenRewrite. It includes a `migrate-mule-to-boot` recipe that also targets Spring Integration. Gabriele Tomassetti's article [Automatic Refactoring With Spring Boot Migrator](https://tomassetti.me/automatic-refactoring-with-spring-boot-migrator/) (2022) walks through it on a sample Mule application. Its last commit was in December 2023. This project takes a narrower approach: standalone OpenRewrite recipes that target Mule 4 and Spring Boot 4, and run through `rewrite-maven-plugin` or Tanzu Spring Application Advisor. Spring Boot Migrator mostly targets Mule 3 syntax; its `flow-ref`, `http:request`, `set-property`, `foreach` and `choice` translators were rewritten here for Mule 4, and `choice` conditions are translated instead of left as `TODO`s.

## Build and test

Requires Java 17 or later. Maven is provided via the Maven Wrapper (`./mvnw`).

```bash
./mvnw clean install
```

This runs the JUnit 5 `RewriteTest` suite in [`MigrateMuleToSpringBootTest.java`](src/test/java/dev/dashaun/rewrite/MigrateMuleToSpringBootTest.java) (covering `<ee:transform>`, `<set-payload>`, complex DataWeave `// TODO` generation, port placeholders, `basePath`, logger expressions, `set-variable`, `flow-ref` and `sub-flow`, `http:request`, `foreach`, `choice`, build-output scanning, flows that need manual review, and the full composite `pom.xml` + file cleanup pipeline) and installs the current snapshot of `dev.dashaun:mule-to-spring-recipes` to your local Maven repository. See [`CONTRIBUTING.md`](CONTRIBUTING.md#releasing) for the release and Artifact Registry publishing steps.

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
