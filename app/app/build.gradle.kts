import java.net.URI
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// Android 构建只读取公开的 API 地址，不读取后端连接配置。
val endpointsFile = rootProject.layout.projectDirectory.file("../src/main/resources/gig-endpoints.properties")
val endpoints = Properties().apply {
    providers.fileContents(endpointsFile).asText.get().reader().use { load(it) }
}

/** 车间版只认项目指定的 HTTPS 地址，避免把开发机的临时覆盖值带进安装包。 */
fun apiBaseUrl(value: String?, release: Boolean): String {
    val uri = requireNotNull(runCatching { URI(value.orEmpty().trim()) }.getOrNull()) {
        "Android API 地址格式无效"
    }
    require(uri.scheme in listOf("http", "https") && uri.host != null &&
            (uri.port == -1 || uri.port in 1..65535) &&
            uri.userInfo == null && uri.query == null && uri.fragment == null) {
        "Android API 地址必须是完整的 HTTP(S) URL，且不能包含账号、查询参数或片段"
    }
    if (release) {
        val host = uri.host.lowercase()
        require(uri.scheme == "https" && !host.startsWith("127.") &&
                host !in setOf("localhost", "10.0.2.2", "0.0.0.0", "[::1]")) {
            "车间版须使用手机可访问的 HTTPS 服务地址"
        }
    }
    return uri.toASCIIString().trimEnd('/') + "/"
}

val releaseApiBase = apiBaseUrl(endpoints.getProperty("gig.android.api-base-url"), release = true)
val debugApiBase = apiBaseUrl(
    providers.gradleProperty("gigApiBase").orNull
        ?: providers.environmentVariable("GIG_API_BASE").orNull
        ?: endpoints.getProperty("gig.android.debug-api-base-url"),
    release = false
)

android {
    namespace = "com.scxd.gig.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.scxd.gig.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 11
        versionName = "1.0.7"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    }

    buildTypes {
        debug {
            buildConfigField("String", "API_BASE_URL", "\"$debugApiBase\"")
            isMinifyEnabled = false
        }
        release {
            buildConfigField("String", "API_BASE_URL", "\"$releaseApiBase\"")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)

    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    debugImplementation(libs.androidx.compose.ui.tooling)
}
