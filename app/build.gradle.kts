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
        versionCode = 1
        versionName = "1.0.0"
    }
    buildTypes {
        release {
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
    // لا مكتبات خارجية وقت التشغيل: Android SDK وKotlin فقط،
    // والخادم عبر واجهات Firebase REST الرسمية.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
