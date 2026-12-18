import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm") version "2.4.21"
    kotlin("plugin.spring") version "2.4.21"
    kotlin("plugin.jpa") version "2.4.21"
    id("org.springframework.boot") version "4.2.0"
}

group = "kh.bhaddict"
version = "0.1.0"

repositories { mavenCentral() }

kotlin {
    jvmToolchain(26)
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
        freeCompilerArgs.add("-Xjdk-release=21")
    }
}

tasks.withType<JavaCompile>().configureEach { options.release.set(21) }

tasks.bootRun {
    workingDir(layout.projectDirectory.asFile)
    systemProperty("bhaddict.sms.dev-directory", layout.buildDirectory.dir("dev-sms").get().asFile.absolutePath)
    val dotenv = layout.projectDirectory.file(".env").asFile
    val processEnvironment = System.getenv()
    if (dotenv.isFile) {
        val assignment = Regex("""(?:export\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=(.*)""")
        dotenv.forEachLine { line ->
            val match = assignment.matchEntire(line.trim().removePrefix("\uFEFF")) ?: return@forEachLine
            val (name, raw) = match.destructured
            if (name !in processEnvironment) {
                val value = raw.trim()
                val quote = value.firstOrNull()
                val closing = if (quote == '"' || quote == '\'') value.indexOf(quote, 1) else -1
                environment(name, if (closing > 0) value.substring(1, closing) else value.substringBefore(" #").trimEnd())
            }
        }
    }
}

dependencies {
    implementation(platform(org.springframework.boot.gradle.plugin.SpringBootPlugin.BOM_COORDINATES))
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.springframework.boot:spring-boot-starter-security-oauth2-resource-server")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-mail")
    implementation("org.springframework.boot:spring-boot-starter-data-redis")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    implementation("tools.jackson.module:jackson-module-kotlin")
    implementation("software.amazon.awssdk:s3:2.60.3")
    implementation("kh.gov.nbc.bakong_khqr:sdk-java:1.0.0.17")
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:3.3.0")
    runtimeOnly("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")
    runtimeOnly("org.xerial:sqlite-jdbc")
    runtimeOnly("org.hibernate.orm:hibernate-community-dialects")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("io.zonky.test:embedded-postgres:2.2.3")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation("com.google.zxing:core:3.5.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform { excludeTags("docker", "live") }
    providers.gradleProperty("testJavaVersion").orNull?.let { version ->
        javaLauncher.set(javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(version.toInt())) })
    }
}

tasks.register<Test>("bakongLiveTest") {
    group = "verification"
    description = "Issues a real KHQR and polls Bakong while you pay it"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    workingDir = projectDir
    useJUnitPlatform { includeTags("live") }
    outputs.upToDateWhen { false }
    outputs.cacheIf { false }
    testLogging.showStandardStreams = true
}

tasks.register<Test>("dockerTest") {
    group = "verification"
    description = "Runs tests that require a Docker engine"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("docker") }
}

tasks.register<Exec>("secretScan") {
    group = "verification"
    description = "Scans Git history for secrets with Gitleaks (redacted output)"
    commandLine("gitleaks", "git", "--redact=100", "--no-banner", "--log-level", "error", ".")
}

val dependencyScanInputs by tasks.registering(Sync::class) {
    from(configurations.runtimeClasspath)
    into(layout.buildDirectory.dir("security/runtime"))
}

tasks.register<Exec>("dependencyVulnerabilityScan") {
    group = "verification"
    description = "Scans resolved runtime dependencies using OWASP Dependency-Check CLI"
    dependsOn(dependencyScanInputs)
    val reports = layout.buildDirectory.dir("reports/dependency-check")
    doFirst { reports.get().asFile.mkdirs() }
    commandLine(
        providers.environmentVariable("DEPENDENCY_CHECK_CLI").getOrElse("dependency-check"),
        "--project", "Bhaddict", "--scan", layout.buildDirectory.dir("security/runtime").get().asFile.absolutePath,
        "--out", reports.get().asFile.absolutePath, "--failOnCVSS", "7"
    )
}
