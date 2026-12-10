plugins {
    id("org.springframework.boot") version "3.5.6"
    id("io.spring.dependency-management") version "1.1.7"
    id("org.owasp.dependencycheck") version "13.0.0"
    java
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.security:spring-security-crypto")
    implementation("org.xerial:sqlite-jdbc:3.50.3.0")
    implementation("io.jsonwebtoken:jjwt-api:0.12.6")
    runtimeOnly("io.jsonwebtoken:jjwt-impl:0.12.6")
    runtimeOnly("io.jsonwebtoken:jjwt-jackson:0.12.6")
    implementation("com.googlecode.owasp-java-html-sanitizer:owasp-java-html-sanitizer:20240325.1")
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(17)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 17
}

dependencyCheck {
    val nvdApiKey = System.getenv("NVD_API_KEY")
    if (nvdApiKey.isNullOrBlank()) {
        logger.warn("NVD_API_KEY is not set: NVD feed updates will be rate-limited and slow")
    } else {
        nvd.apiKey = nvdApiKey
    }
    // Dependency-Check >= 12.2.2 widens the NVD reference URL column. Earlier 12.1.x
    // builds crashed on long CVE-2026 reference URLs ("Value too long for column URL
    // CHARACTER VARYING(1000)") and could never finish the feed update.
    nvd.validForHours = 24
    // Report-only posture: the scan publishes findings to the artifact but does not fail
    // the build on transitive CVEs that cannot be patched inside this project. Findings
    // are triaged manually from the report (app/build/reports/dependency-check).
}
