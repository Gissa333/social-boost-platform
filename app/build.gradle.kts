import java.io.File
import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// الأيقونة ملف ثنائي لا يمر عبر موصل GitHub النصي، لذا تُحفظ
// Base64 نصيًا وتُفك هنا وقت تهيئة البناء إلى res/drawable-nodpi.
fun decodeAsset(sourceName: String, targetName: String) {
    val source = File(projectDir, sourceName)
    if (!source.exists()) return
    val target = File(projectDir, "src/main/res/drawable-nodpi/$targetName")
    target.parentFile.mkdirs()
    val cleaned = source.readText().replace(Regex("\\s"), "")
    target.writeBytes(Base64.getDecoder().decode(cleaned))
}
decodeAsset("icon.png.b64", "ic_launcher.png")

android {
    namespace = "com.waqas.socialboost"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.waqas.socialboost"
        minSdk = 24
        targetSdk = 34
        versionCode = 2
        versionName = "1.1.0"
    }
    // مفتاح توقيع ثابت من أسرار GitHub Actions فقط؛ لا يوضع
    // المفتاح ولا كلمات مروره في المستودع العام. دون الأسرار
    // يعود البناء لمفتاح debug المؤقت، وعندها لا يعمل دخول
    // قوقل لأن بصمة SHA-1 تتغير كل بناء.
    signingConfigs {
        create("stable") {
            val storePath = System.getenv("RELEASE_STORE_FILE")
            if (!storePath.isNullOrBlank()) {
                storeFile = File(storePath)
                storePassword = System.getenv("RELEASE_STORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
                storeType = "PKCS12"
            }
        }
    }
    buildTypes {
        debug {
            if (!System.getenv("RELEASE_STORE_FILE").isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("stable")
            }
        }
        release {
            if (!System.getenv("RELEASE_STORE_FILE").isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("stable")
            }
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    // دخول قوقل عبر Credential Manager الرسمي، ودخول فيسبوك
    // عبر حزمة Meta الرسمية؛ والخادم عبر Firebase REST.
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("com.facebook.android:facebook-login:17.0.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
