package com.example.data.root

/**
 * Strict validation and POSIX shell quoting utilities to prevent shell injection
 * or accidental destructive path expansion when running commands under `su`.
 */
object ShellEscaper {

    private val validPackageRegex = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$")
    private val safeSegmentRegex = Regex("^[a-zA-Z0-9._-]+$")

    fun isValidPackageName(packageName: String): Boolean {
        return packageName.isNotBlank() &&
            packageName.length <= 200 &&
            validPackageRegex.matches(packageName)
    }

    fun requireValidPackageName(packageName: String): String {
        require(isValidPackageName(packageName)) {
            "Invalid Android package identifier: '$packageName'"
        }
        return packageName
    }

    fun sanitizeFolderName(name: String): String {
        val cleaned = name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .trim('_')
            .take(64)
        return if (cleaned.isNotBlank() && safeSegmentRegex.matches(cleaned)) cleaned else "AppPackage"
    }

    /**
     * Wraps an arbitrary string in POSIX single quotes, escaping embedded single quotes safely.
     */
    fun quote(value: String): String {
        return "'" + value.replace("'", "'\"'\"'") + "'"
    }

    /**
     * Ensures a path is an absolute, non-root, non-traversal filesystem path before using with rm/mv.
     */
    fun requireSafeDeletablePath(path: String): String {
        val normalized = path.trim()
        require(normalized.startsWith("/")) { "Path must be absolute: $normalized" }
        require(!normalized.contains("..")) { "Path traversal rejected: $normalized" }
        val forbidden = setOf(
            "/", "/system", "/system/app", "/system/priv-app",
            "/product", "/product/app", "/product/priv-app",
            "/system_ext", "/system_ext/app", "/system_ext/priv-app",
            "/mi_ext", "/mi_ext/product", "/mi_ext/product/app", "/mi_ext/product/priv-app",
            "/vendor", "/vendor/app", "/odm", "/cust",
            "/data", "/data/app", "/data/data", "/data/user", "/data/user/0",
            "/data/user_de", "/data/user_de/0", "/data/media", "/data/media/0",
            "/data/adb", "/data/adb/modules", "/data/system"
        )
        require(normalized.trimEnd('/') !in forbidden) {
            "Refusing destructive operation on protected root directory: $normalized"
        }
        return normalized
    }
}
