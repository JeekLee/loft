import net.ltgt.gradle.errorprone.errorprone

// loft.v1 wire protocol: Java classes generated from packages/protocol/proto. Only runnable:server's realtime
// adapter depends on this module.
plugins {
    `java-library`
    id("loft.java-conventions")
    alias(libs.plugins.protobuf)
}

sourceSets {
    main {
        proto {
            srcDir(rootProject.layout.projectDirectory.dir("../../packages/protocol/proto"))
        }
    }
}

dependencies {
    api(libs.protobuf.java)
}

protobuf {
    protoc {
        artifact = libs.protobuf.protoc.get().toString()
    }
}

// Generated code is not ours to format or lint.
spotless {
    java {
        targetExclude("build/generated/**")
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.errorprone {
        disableWarningsInGeneratedCode = true
        excludedPaths = ".*/build/generated/.*"
    }
}
