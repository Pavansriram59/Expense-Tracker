import java.net.URI

    plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
}

val gmailLinkHost = providers.gradleProperty("FINANCE_GMAIL_ANDROID_HOST")
    .orElse(providers.environmentVariable("FINANCE_GMAIL_ANDROID_HOST"))
    .getOrElse("truespend.pavansriram08.workers.dev")
require(gmailLinkHost.matches(Regex("[a-z0-9-]+(\\.[a-z0-9-]+)+"))) {
    "FINANCE_GMAIL_ANDROID_HOST must be a lowercase HTTPS App Link hostname."
}

fun backendUrl(setting: String, defaultUrl: String, allowLocalHttp: Boolean = false): String {
    val value = providers.gradleProperty(setting)
        .orElse(providers.environmentVariable(setting))
        .getOrElse(defaultUrl)
    val uri = runCatching { URI(value) }.getOrNull()
    val localHost = uri?.host in setOf("10.0.2.2", "127.0.0.1", "localhost")
    require(
        uri != null && uri.host != null &&
            (uri.scheme == "https" || (allowLocalHttp && uri.scheme == "http" && localHost)) &&
            uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null &&
            (uri.port == -1 || uri.port in 1..65535) && uri.rawPath.endsWith("/")
    ) {
        val schemes = if (allowLocalHttp) "HTTPS (or local debug HTTP)" else "HTTPS"
        "$setting must use $schemes, end in '/', and include no credentials, query, or fragment."
    }
    // ASCII URI syntax cannot contain Java string delimiters or escape characters.
    return "\"${uri.toASCIIString()}\""
}

android {
    namespace = "com.financetracker"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.financetracker"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["gmailLinkHost"] = gmailLinkHost
        buildConfigField("String", "GMAIL_LINK_HOST", "\"$gmailLinkHost\"")
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            buildConfigField(
                "String", "API_BASE_URL",
                backendUrl("FINANCE_DEBUG_API_BASE_URL", "https://truespend-zez7.onrender.com/api/v1/", allowLocalHttp = true),
            )
        }
        release {
            buildConfigField(
                "String", "API_BASE_URL",
                backendUrl("FINANCE_RELEASE_API_BASE_URL", "https://truespend-zez7.onrender.com/api/v1/"),
            )
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencyLocking {
    lockAllConfigurations()
}

dependencies {
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.icons)
    implementation(libs.androidx.compose.preview)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.compose.tooling)
    debugImplementation(libs.androidx.compose.test.manifest)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.test)
    androidTestImplementation(libs.androidx.test.runner)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.kotlinx.coroutines)

    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.work)
    implementation(libs.androidx.work.runtime)

    implementation(libs.retrofit)
    implementation(libs.retrofit.serialization)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
