package com.xialiangok.xlreader.data

import androidx.compose.runtime.Immutable
@Immutable
data class OpenSourceProject(
    val name: String,
    val license: String,
    val note: String,
)

val bundledOpenSourceProjects: List<OpenSourceProject> = listOf(

    OpenSourceProject(
        name ="xlreader" ,
        license="Apache License 2.0",
        note="https://github.com/XLOk2568/xlreader",
    ),
    OpenSourceProject(
        name = "WearFiles",
        license = "Apache-2.0",
        note = "https://github.com/dertefter/WearFiles"
    ),
    OpenSourceProject(
        name = "AndroidX / Jetpack",
        license = "Apache-2.0",
        note = "https://github.com/androidx/androidx",
    ),
    OpenSourceProject(
        name = "Kotlin标准库",
        license = "Apache-2.0",
        note = "https://github.com/JetBrains/kotlin/tree/master/libraries/stdlib",
    ),
    OpenSourceProject(
        name = "NanoHTTPD",
        license = "BSD-3-Clause",
        note = "https://github.com/NanoHttpd/nanohttpd",
    ),
    OpenSourceProject(
        name = "kotlinx.coroutines",
        license = "Apache-2.0",
        note = "https://github.com/Kotlin/kotlinx.coroutines",
    ),
)
const val BUILD_REFERENCE_NOTE: String =
    "基于 dertefter/WearFiles（Apache-2.0）"
