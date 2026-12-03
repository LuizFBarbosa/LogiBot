import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// :engine é Kotlin puro (sem Android) para rodar igual no app, nos testes e no :levelcheck.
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
    implementation(libs.kotlinx.serialization.json)

    testImplementation(platform(libs.junit5.bom))
    testImplementation(libs.junit5.jupiter)
    testRuntimeOnly(libs.junit5.launcher)
}

// Os testes leem as fases reais do app (assets) para validar trace, referência e scrubber.
tasks.test {
    val assets = rootProject.layout.projectDirectory.dir("app/src/main/assets")
    inputs.dir(assets).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("assets")
    systemProperty("logibot.assetsDir", assets.asFile.absolutePath)
}
