plugins {
	kotlin("jvm") version "2.4.21"
	kotlin("plugin.spring") version "2.4.21"
	id("org.springframework.boot") version "4.2.0"
	id("io.spring.dependency-management") version "1.1.7"
	kotlin("plugin.jpa") version "2.4.21"
}

group = "io.github.hiyuuna"
version = runCatching {
	providers.exec {
		commandLine("git", "describe", "--tags", "--always")
		isIgnoreExitValue = true
	}.standardOutput.asText.get().trim()
}.getOrDefault("").removePrefix("v").ifEmpty { "0.0.0-dev" }

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(21)
	}
}

repositories {
	mavenCentral()
}

dependencies {
	implementation("org.springframework.boot:spring-boot-starter-webmvc")
	implementation("org.jetbrains.kotlin:kotlin-reflect")
	implementation("tools.jackson.module:jackson-module-kotlin")
	testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
	testImplementation("org.jetbrains.kotlin:kotlin-test-junit5")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")

	implementation("org.springframework.boot:spring-boot-starter-data-jpa")
	implementation("org.springframework.boot:spring-boot-starter-cache")
	implementation("com.github.ben-manes.caffeine:caffeine")
	runtimeOnly("com.mysql:mysql-connector-j")
	implementation("org.springframework.boot:spring-boot-starter-flyway")
	implementation("org.flywaydb:flyway-mysql")
	implementation("org.apache.lucene:lucene-core:10.6.0")
	// 로그인 비밀번호 해시(Argon2id)만 쓴다. Spring Security 웹 설정은 넣지 않아서 기존 API 동작은 그대로다.
	implementation("org.springframework.security:spring-security-crypto")
	runtimeOnly("org.bouncycastle:bcprov-jdk18on:1.80")
}

kotlin {
	compilerOptions {
		freeCompilerArgs.addAll("-Xjsr305=strict")
	}
}

tasks.processResources {
	from("web/dist") {
		into("static")
	}
}

springBoot {
	buildInfo()
}

tasks.bootJar {
	archiveFileName = "trendtaker.jar"
}

tasks.withType<Test> {
	useJUnitPlatform()
}
