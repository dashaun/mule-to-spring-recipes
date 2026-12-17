package dev.dashaun.rewrite;

import org.openrewrite.ExecutionContext;
import org.openrewrite.Recipe;
import org.openrewrite.Tree;
import org.openrewrite.TreeVisitor;
import org.openrewrite.marker.Markers;
import org.openrewrite.xml.XmlIsoVisitor;
import org.openrewrite.xml.tree.Content;
import org.openrewrite.xml.tree.Xml;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Flags {@code pom.xml} properties whose names match a version property in the Spring Boot dependency management,
 * such as {@code slf4j.version} or {@code spring-security.version}. Mule projects with custom Java code often pin
 * these for the Mule runtime; once the project inherits {@code spring-boot-starter-parent}, the old values override
 * the versions Spring Boot manages and can break startup. The property is left unchanged so a developer decides.
 */
public class FlagSpringBootManagedVersionOverrides extends Recipe {

    static final String SPRING_BOOT_VERSION = "4.1.3";
    static final String MARKER = "TODO: Manual review required - this property overrides";
    private static final String PROPERTY_LIST = "/META-INF/rewrite/spring-boot-" + SPRING_BOOT_VERSION
            + "-version-properties.txt";
    private static final Set<String> MANAGED_VERSION_PROPERTIES = loadPropertyNames();

    @Override
    public String getDisplayName() {
        return "Flag pom properties that override Spring Boot managed versions";
    }

    @Override
    public String getDescription() {
        return "Adds a manual-review comment above each `pom.xml` property that has the same name as a version "
                + "property in Spring Boot " + SPRING_BOOT_VERSION + " dependency management, such as "
                + "`slf4j.version`. The property value is not changed.";
    }

    @Override
    public TreeVisitor<?, ExecutionContext> getVisitor() {
        return new XmlIsoVisitor<>() {
            @Override
            public Xml.Document visitDocument(Xml.Document document, ExecutionContext ctx) {
                if (!document.getSourcePath().getFileName().toString().equals("pom.xml")) {
                    return document;
                }
                return super.visitDocument(document, ctx);
            }

            @Override
            public Xml.Tag visitTag(Xml.Tag tag, ExecutionContext ctx) {
                Xml.Tag t = super.visitTag(tag, ctx);
                if (!"properties".equals(t.getName()) || t.getContent() == null
                        || !isProjectProperties(getCursor())) {
                    return t;
                }
                List<Content> updated = new ArrayList<>();
                boolean changed = false;
                Content previous = null;
                for (Content content : t.getContent()) {
                    if (content instanceof Xml.Tag property
                            && MANAGED_VERSION_PROPERTIES.contains(property.getName())
                            && !(previous instanceof Xml.Comment comment && comment.getText().contains(MARKER))) {
                        updated.add(new Xml.Comment(Tree.randomId(), property.getPrefix(), Markers.EMPTY,
                                " " + MARKER + " the " + property.getName() + " that Spring Boot "
                                        + SPRING_BOOT_VERSION + " manages. Remove it unless this version is required. "));
                        changed = true;
                    }
                    updated.add(content);
                    previous = content;
                }
                return changed ? t.withContent(updated) : t;
            }
        };
    }

    private static boolean isProjectProperties(org.openrewrite.Cursor cursor) {
        Object parent = cursor.getParentTreeCursor().getValue();
        return parent instanceof Xml.Tag parentTag && "project".equals(parentTag.getName());
    }

    private static Set<String> loadPropertyNames() {
        try (InputStream in = FlagSpringBootManagedVersionOverrides.class.getResourceAsStream(PROPERTY_LIST)) {
            if (in == null) {
                throw new IllegalStateException("Missing resource " + PROPERTY_LIST);
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            return reader.lines().map(String::trim).filter(line -> !line.isEmpty()).collect(Collectors.toSet());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
