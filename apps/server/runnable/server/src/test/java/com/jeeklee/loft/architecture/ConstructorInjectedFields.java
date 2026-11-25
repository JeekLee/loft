package com.jeeklee.loft.architecture;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePathScanner;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaModifier;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.tools.ToolProvider;

/** Class files erase field initializers; parse source syntax to retain that exact scope boundary. */
final class ConstructorInjectedFields {
    private static final Map<String, Boolean> INITIALIZED = readInitializers();

    static boolean includes(JavaField field) {
        if (!field.getModifiers().contains(JavaModifier.FINAL)
                || field.getModifiers().contains(JavaModifier.STATIC)) return false;
        Boolean initialized = INITIALIZED.get(field.getFullName());
        if (initialized == null) throw new IllegalStateException("No source declaration for " + field.getFullName());
        return !initialized;
    }

    private static Map<String, Boolean> readInitializers() {
        Path root = Path.of("").toAbsolutePath();
        while (root != null && !Files.isDirectory(root.resolve("docs"))) root = root.getParent();
        if (root == null) throw new IllegalStateException("Cannot locate repository source root");
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("Field initializer rule requires a JDK");
        Map<String, Boolean> initialized = new HashMap<>();
        try (var paths = Files.walk(root.resolve("apps/server"));
                var files = compiler.getStandardFileManager(null, null, null)) {
            var sources = paths.filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> !p.toString().contains("/build/"))
                    .filter(p -> p.toString().contains("/src/main/java/")
                            || p.toString().contains("/src/test/java/")
                            || p.toString().contains("/src/testFixtures/java/"))
                    .toList();
            JavacTask parser = (JavacTask) compiler.getTask(
                    null, files, null, List.of("-proc:none"), null, files.getJavaFileObjectsFromPaths(sources));
            for (var unit : parser.parse()) {
                new TreePathScanner<Void, String>() {
                    @Override
                    public Void visitClass(ClassTree type, String owner) {
                        String name = owner == null
                                ? unit.getPackageName() + "." + type.getSimpleName()
                                : owner + "$" + type.getSimpleName();
                        return super.visitClass(type, name);
                    }

                    @Override
                    public Void visitVariable(VariableTree field, String owner) {
                        if (owner != null && getCurrentPath().getParentPath().getLeaf() instanceof ClassTree) {
                            initialized.put(owner + "." + field.getName(), field.getInitializer() != null);
                        }
                        return super.visitVariable(field, owner);
                    }
                }.scan(unit, null);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot inspect field initializers", e);
        }
        return Map.copyOf(initialized);
    }

    private ConstructorInjectedFields() {}
}
