pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

// 标准仓库即可构建。若在国内网络下拉取依赖慢，可在用户级 Gradle 初始化脚本里
// 前置华为云/阿里云镜像（此处的标准仓库会作为兜底保留）。
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        google()
        mavenCentral()
    }
}

// Miuix 0.9.5-rc03 的 AAR 目前只发布在 Maven Central：在可能的镜像脚本之后
// 把 Maven Central 排到最前，保证挂了国内镜像的机器也能解析到（仅本工程生效）。
gradle.settingsEvaluated {
    dependencyResolutionManagement.repositories.apply {
        clear()
        mavenCentral()
        google()
        maven("https://maven.aliyun.com/repository/google")
        maven("https://maven.aliyun.com/repository/central")
        maven("https://maven.aliyun.com/repository/public")
        maven("https://repo.huaweicloud.com/repository/maven/")
    }
}

rootProject.name = "QingYou"
include(":app")