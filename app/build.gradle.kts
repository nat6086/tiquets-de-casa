plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "cat.tiquetsdecasa"
    compileSdk = 35
    defaultConfig {
        applicationId = "cat.tiquetsdecasa"
        minSdk = 26
        targetSdk = 35
        versionCode = 20
        versionName = "2.0"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }
    // Clau pròpia opcional: si hi ha keystore/tdc.jks i les variables, les APK successives es poden actualitzar sense perdre dades.
    val ks = rootProject.file("keystore/tdc.jks")
    val ksPass = System.getenv("TDC_STORE_PASSWORD")
    if (ks.exists() && ksPass != null) signingConfigs.create("propi") { storeFile = ks; storePassword = ksPass; keyAlias = System.getenv("TDC_KEY_ALIAS") ?: "tdc"; keyPassword = System.getenv("TDC_KEY_PASSWORD") ?: ksPass }
    buildTypes {
        val own = signingConfigs.findByName("propi")
        debug { if (own != null) signingConfig = own }
        release { isMinifyEnabled = false; signingConfig = own ?: signingConfigs.getByName("debug") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf("androidx.compose.material3.ExperimentalMaterial3Api", "androidx.compose.foundation.layout.ExperimentalLayoutApi", "androidx.compose.foundation.ExperimentalFoundationApi").map { "-opt-in=$it" }
    }
    buildFeatures { compose = true; buildConfig = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
    sourceSets { getByName("test").assets.srcDir("$projectDir/schemas") }
    packaging { resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/DEPENDENCIES", "META-INF/versions/9/OSGI-INF/MANIFEST.MF", "META-INF/LICENSE.md", "META-INF/NOTICE.md") }
    lint { abortOnError = false }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    // En Java, els DAO que hereten de TableDao<T> xoquen pels comodins de List<? extends T>.
    arg("room.generateKotlin", "true")
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.activity.compose)
    implementation(libs.navigation.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore)
    implementation(libs.work)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.mlkit.text)
    implementation(libs.pdfbox)
    implementation(libs.zxing)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.serialization.json)
    // CameraX exposa ListenableFuture i Firestore en substitueix la biblioteca petita: cal Guava al classpath de compilació.
    implementation(libs.guava)
    implementation(libs.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.room.testing)
}
