import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val releaseSigningPropertiesFile = rootProject.file("keystore/keystore.properties")
val releaseSigningProperties = Properties()
if (releaseSigningPropertiesFile.isFile) {
    releaseSigningPropertiesFile.inputStream().use { releaseSigningProperties.load(it) }
}
val hasReleaseSigning = releaseSigningPropertiesFile.isFile

android {
    namespace = "io.github.meiyongai.toki"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.meiyongai.toki"
        minSdk = 28
        targetSdk = 35
        versionCode = 16
        versionName = "1.0.15"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(requireNotNull(releaseSigningProperties.getProperty("storeFile")))
                storePassword = requireNotNull(releaseSigningProperties.getProperty("storePassword"))
                keyAlias = requireNotNull(releaseSigningProperties.getProperty("keyAlias"))
                keyPassword = requireNotNull(releaseSigningProperties.getProperty("keyPassword"))
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            } else {
                logger.warn("Release signing is not configured; create keystore/keystore.properties before publishing.")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // 应用内语言选择必须在离线环境下可用，所有语言随同一安装包分发。
    bundle {
        language {
            enableSplit = false
        }
    }

    // 语言测试直接验证编译后的Android资源选择，而非只比较XML键名。
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperties["robolectric.dependency.repo.url"] = "https://repo.maven.apache.org/maven2"
            // repo1 intermittently returns 404 for Robolectric checksum files.
        }
    }
}

dependencies {
    // libxposed 现代化 API：仅在编译期间参与类型检查，运行时由 LSPosed 框架在宿主进程中提供
    compileOnly("io.github.libxposed:api:102.0.0")
    implementation("io.github.libxposed:service:102.0.0")
    implementation("org.smali:dexlib2:2.5.2") {
        exclude(group = "com.google.guava", module = "guava")
    }
    implementation("com.google.guava:guava:33.7.1-android")
    implementation("org.luckypray:dexkit:2.0.7")

    // Jetpack Compose BOM 依赖版本对齐
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.ui:ui")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    testImplementation("junit:junit:4.13.2")
    // 在 JVM 中驱动真实模块入口，验证按功能安装与全关会话诊断。
    testImplementation("io.github.libxposed:api:102.0.0")
    // 仅在 JVM 单元测试中提供 Android org.json 的实现，不进入 APK。
    testImplementation("org.json:json:20240303")
    // 仅用于在 JVM 中验证 Android Bundle 诊断数据，不进入模块 APK。
    testImplementation("org.robolectric:robolectric:4.17")
    // 仅用于本地多语言布局测量及交互回归，不进入模块 APK。
    testImplementation("androidx.compose.ui:ui-test-junit4")
}

// Explicit runner-only entry point, not a JUnit test: normal/no-sample suites gain no skips.
// The helper lives only on the test classpath and never enters the production APK.
afterEvaluate {
    val hostDiagnosticTest = tasks.named<org.gradle.api.tasks.testing.Test>("testDebugUnitTest").get()
    tasks.register<JavaExec>("diagnoseVideoLabelArea") {
        group = "verification"
        description = "Opt-in bounded 48.0.2 video label area DEX evidence (requires private runner sample)"
        dependsOn("compileDebugUnitTestJavaWithJavac")
        classpath = hostDiagnosticTest.classpath + hostDiagnosticTest.testClassesDirs
        mainClass.set("io.github.meiyongai.toki.diagnostics.VideoLabelAreaDiagnostics")
        maxHeapSize = "3g"
        val sample = providers.gradleProperty("videoLabelApk")
            .orElse(rootProject.layout.projectDirectory.file("validation/feed/tiktok-global-48.0.2.apk").asFile.absolutePath)
        val output = providers.gradleProperty("videoLabelOut")
            .orElse(rootProject.layout.buildDirectory.dir("diagnostics/video-label-area").map { it.asFile.absolutePath })
        doFirst {
            check(providers.gradleProperty("videoLabelDiagnostics").orNull == "true") {
                "Requires -PvideoLabelDiagnostics=true; never enabled by a normal test run"
            }
            args(sample.get(), output.get())
        }
    }
}

afterEvaluate {
    val hostDiagnosticTest = tasks.named<org.gradle.api.tasks.testing.Test>("testDebugUnitTest").get()
    tasks.register<JavaExec>("diagnoseThreeFailures") {
        group = "verification"
        description = "Opt-in bounded 48.0.2 three failure DEX evidence (requires private runner sample)"
        dependsOn("compileDebugUnitTestJavaWithJavac")
        classpath = hostDiagnosticTest.classpath + hostDiagnosticTest.testClassesDirs
        mainClass.set("io.github.meiyongai.toki.diagnostics.ThreeFailuresDiagnostics")
        maxHeapSize = "3g"
        val sample = providers.gradleProperty("threeFailuresApk")
            .orElse(rootProject.layout.projectDirectory.file("validation/feed/tiktok-global-48.0.2.apk").asFile.absolutePath)
        val output = providers.gradleProperty("threeFailuresOut")
            .orElse(rootProject.layout.buildDirectory.dir("diagnostics/three-failures").map { it.asFile.absolutePath })
        doFirst {
            check(providers.gradleProperty("threeFailuresDiagnostics").orNull == "true") {
                "Requires -PthreeFailuresDiagnostics=true; never enabled by a normal test run"
            }
            args(sample.get(), output.get())
        }
    }
}
