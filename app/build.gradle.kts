plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "br.assistente.voz"
    compileSdk = 35
    defaultConfig {
        applicationId = "br.assistente.voz"
        minSdk = 26
        targetSdk = 34
        // Soma 100 para continuar maior que as versões já instaladas se o repositório for recriado.
        versionCode = 100 + (System.getenv("GITHUB_RUN_NUMBER") ?: "0").toInt()
        versionName = "1.0.$versionCode"
    }
    // A chave pessoal nunca fica no repositório: vem de variáveis de ambiente (segredos do GitHub).
    // Sem ela, o APK sai com a chave de teste e serve só para conferir a montagem.
    val chave = System.getenv("ASSINATURA_ARQUIVO")
    if (chave != null) signingConfigs.create("pessoal") {
        storeFile = file(chave)
        storePassword = System.getenv("ASSINATURA_SENHA")
        keyAlias = "assistente"
        keyPassword = System.getenv("ASSINATURA_SENHA")
    }
    buildTypes { release { signingConfig = signingConfigs.getByName(if (chave != null) "pessoal" else "debug") } }
    // Mesmo app e mesma chave: a completa instala por cima da leve sem perder os lembretes.
    flavorDimensions += "versao"
    productFlavors {
        create("completo") { dimension = "versao" }
        create("leve") { dimension = "versao"; versionNameSuffix = "-leve" }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { it.maxParallelForks = 2; it.systemProperty("robolectric.pixelCopyRenderMode", "hardware") }
    }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
