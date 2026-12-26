package com.waqas.socialboost.net

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * إعدادات اتصال منصة الترويج بسيرفر Firebase الخاص بها.
 *
 * هذا هو الملف الوحيد الذي تُحقن فيه الإعدادات عند إنشاء
 * مشروع Firebase الجديد للمنصة: املأ PROJECT_ID وWEB_API_KEY
 * من إعدادات المشروع (تطبيق ويب)، وفعّل في Firebase Console:
 * Authentication ثم Email/Password، وFirestore Database،
 * وانشر قواعد firestore.rules الموجودة في جذر المشروع.
 *
 * دخول قوقل يحتاج إضافة مزود Google في Firebase Auth وعميل
 * OAuth للويب (GOOGLE_WEB_CLIENT_ID) وبصمة SHA-1 للتطبيق.
 * دخول فيسبوك يحتاج تطبيقًا في Meta for Developers ومعرّفه
 * وسرّه في مزود Facebook داخل Firebase Auth (FACEBOOK_APP_ID).
 * حُقنت إعدادات مشروع waqas-social-boost؛ الوضع التجريبي المحلي لا يعمل إلا عند غياب الإعدادات.
 */
object FirebaseConfig {
    const val PROJECT_ID: String = "waqas-social-boost"
    const val WEB_API_KEY: String = "AIzaSyDqaMvbUEdIIwC_l4wcuUT_t1SfmQwP8_Q"
    const val AUTH_DOMAIN: String = "waqas-social-boost.firebaseapp.com"
    const val STORAGE_BUCKET: String = "waqas-social-boost.firebasestorage.app"
    const val MESSAGING_SENDER_ID: String = "349397142800"
    const val APP_ID: String = "1:349397142800:web:1fad3e5ceb30c14cdbe995"
    const val GOOGLE_WEB_CLIENT_ID: String = ""
    const val FACEBOOK_APP_ID: String = ""

    val isEmbedded: Boolean
        get() = PROJECT_ID.isNotBlank() && WEB_API_KEY.isNotBlank()

    val googleReady: Boolean get() = isEmbedded && GOOGLE_WEB_CLIENT_ID.isNotBlank()
    val facebookReady: Boolean get() = isEmbedded && FACEBOOK_APP_ID.isNotBlank()
}
