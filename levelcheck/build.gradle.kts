import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// :levelcheck roda só no build/CI (nunca entra no APK): valida e resolve as fases.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":engine"))
    implementation(libs.kotlinx.serialization.json)

    testImplementation(platform(libs.junit5.bom))
    testImplementation(libs.junit5.jupiter)
    testRuntimeOnly(libs.junit5.launcher)
}

val assetsDir: Directory = rootProject.layout.projectDirectory.dir("app/src/main/assets")
val reportFile: Provider<RegularFile> = layout.buildDirectory.file("levelcheck-report.md")
// Tempo máximo do Solver B por fase: -Plevelcheck.timeoutSec=60
val timeoutSec: String = providers.gradleProperty("levelcheck.timeoutSec").getOrElse("60")

// Capturar só Strings (não vals do script) para ser compatível com o configuration cache.
// -Plevelcheck.assetsDir=<pasta> verifica outra pasta (útil para testar fases novas isoladas).
val assetsPath = providers.gradleProperty("levelcheck.assetsDir").getOrElse(assetsDir.asFile.absolutePath)
val reportPath = reportFile.get().asFile.absolutePath

val verifyLevels = tasks.register<JavaExec>("verifyLevels") {
    group = "verification"
    description = "Verifica as fases (referência, Solver A/B, portão de conceito, dicas, lock) e gera o relatório."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("br.com.logibot.levelcheck.MainKt")
    inputs.dir(assetsDir).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("assets")
    outputs.file(reportFile)
    args(assetsPath, reportPath, "verify", timeoutSec)
}

tasks.register<JavaExec>("updateLevelsLock") {
    group = "verification"
    description = "Regrava app/src/main/assets/levels.lock.json a partir das fases atuais."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("br.com.logibot.levelcheck.MainKt")
    outputs.upToDateWhen { false }
    args(assetsPath, reportPath, "update", timeoutSec)
}

tasks.test {
    inputs.dir(assetsDir).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("assets")
    systemProperty("logibot.assetsDir", assetsPath)
}

// `./gradlew build` (e o CI) executa a verificação de fases.
tasks.named("check") { dependsOn(verifyLevels) }
