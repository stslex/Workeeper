// SPDX-License-Identifier: GPL-3.0-only
import java.io.File
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

private const val PACKAGE = "io.github.stslex.workeeper"
private const val ANDROID = "http://schemas.android.com/apk/res/android"
private const val CAMERA = "android.hardware.camera"
private const val WATCH = "android.hardware.type.watch"

private data class Apk(val path: String, val applicationId: String, val watch: Boolean)

internal fun checkManifest(xml: String, applicationId: String, watch: Boolean) {
    val builder = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "")
        setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
    }.newDocumentBuilder()
    val root = xml.byteInputStream().use { builder.parse(it).documentElement }
    check(root.namespaceURI == null && root.tagName == "manifest" && root.getAttribute("package") == applicationId) {
        "Expected $applicationId, found ${root.getAttribute("package")}"
    }
    val children = root.childNodes
    val features = (0 until children.length).mapNotNull { index ->
        val node = children.item(index) as? Element ?: return@mapNotNull null
        if (node.namespaceURI != null || node.tagName != "uses-feature") return@mapNotNull null
        val required = node.getAttributeNodeNS(ANDROID, "required")?.value ?: "true"
        node.getAttributeNS(ANDROID, "name") to required
    }
    val watches = features.filter { it.first == WATCH }
    check(watches == if (watch) listOf(WATCH to "true") else emptyList()) { "Unexpected watch features $watches" }
    if (!watch) {
        val cameras = features.filter { it.first == CAMERA || it.first.startsWith("$CAMERA.") }
        check(CAMERA to "false" in cameras && cameras.all { it.second == "false" }) {
            "The phone must explicitly opt out of camera hardware requirements. Found $cameras"
        }
    }
}

fun main(args: Array<String>) {
    val root = File(args.single(), "app")
    val sdk = System.getenv("ANDROID_HOME")?.takeIf(String::isNotBlank) ?: checkNotNull(System.getenv("ANDROID_SDK_ROOT"))
    val analyzer = File(sdk, "cmdline-tools/latest/bin/apkanalyzer")
    listOf(
        Apk("dev/build/outputs/apk/debug/dev-debug.apk", "$PACKAGE.dev", false),
        Apk("wear/build/outputs/apk/dev/debug/wear-dev-debug.apk", "$PACKAGE.dev", true),
        Apk("store/build/outputs/apk/debug/store-debug.apk", PACKAGE, false),
    ).forEach { artifact ->
        val file = root.resolve(artifact.path)
        val process = ProcessBuilder(analyzer.absolutePath, "manifest", "print", file.absolutePath)
            .redirectError(ProcessBuilder.Redirect.INHERIT)
            .start()
        val xml = process.inputStream.bufferedReader().use { it.readText() }
        check(process.waitFor() == 0) { "Cannot read ${file.name}" }
        checkManifest(xml, artifact.applicationId, artifact.watch)
        println("${file.name} verified for ${artifact.applicationId}")
    }
}
