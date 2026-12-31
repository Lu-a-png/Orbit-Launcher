import java.util.Properties

plugins {
    id("com.android.application")
}

val signingProps = Properties().apply {
    val home = System.getenv("HOME") ?: System.getProperty("user.home")
    val f = file("$home/workspace/orbit-signing/signing.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

// No CI os valores vêm dos segredos do repositório; localmente, do arquivo
// fora do projeto. Sem nenhum dos dois, a compilação para com erro claro:
// nunca assinar com chave efêmera em silêncio.
fun signingValue(envName: String, propName: String): String =
    System.getenv(envName)?.takeIf { it.isNotBlank() }
        ?: signingProps.getProperty(propName)
        ?: throw GradleException("Assinatura não configurada: falta $envName (CI) ou $propName (signing.properties local).")

android {
    namespace = "br.com.orbitlauncher.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "br.com.orbitlauncher.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 6
        versionName = "0.1.5"
    }

    signingConfigs {
        create("release") {
            storeFile = file(signingValue("ORBIT_KEYSTORE_FILE", "storeFile"))
            storePassword = signingValue("ORBIT_KEYSTORE_PASSWORD", "storePassword")
            keyAlias = signingValue("ORBIT_KEY_ALIAS", "keyAlias")
            keyPassword = signingValue("ORBIT_KEY_PASSWORD", "keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            // Debug também usa a chave definitiva: nunca chave efêmera no aparelho.
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
