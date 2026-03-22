package com.example.asyncdemo.support

import org.junit.jupiter.api.extension.BeforeAllCallback
import org.junit.jupiter.api.extension.ExtensionContext
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class DockerComposeExtension : BeforeAllCallback {

    override fun beforeAll(context: ExtensionContext) {
        DockerComposeManager.ensureStarted()
    }

    object DockerComposeManager {
        private val started = AtomicBoolean(false)

        fun ensureStarted() {
            if (!started.compareAndSet(false, true)) return

            val rootDir = findProjectRoot()
            println("[DockerCompose] Starting containers in: $rootDir")

            val process = ProcessBuilder("docker", "compose", "up", "-d", "--wait")
                .directory(rootDir)
                .inheritIO()
                .start()

            val finished = process.waitFor(2, TimeUnit.MINUTES)
            if (!finished || process.exitValue() != 0) {
                throw IllegalStateException("docker compose up failed (finished=$finished, exitCode=${if (finished) process.exitValue() else "timeout"})")
            }

            Runtime.getRuntime().addShutdownHook(Thread {
                println("[DockerCompose] Stopping containers...")
                ProcessBuilder("docker", "compose", "down", "--volumes")
                    .directory(rootDir)
                    .inheritIO()
                    .start()
                    .waitFor(1, TimeUnit.MINUTES)
            })
        }

        private fun findProjectRoot(): File {
            var dir = File(System.getProperty("user.dir"))
            while (dir.parentFile != null) {
                if (File(dir, "docker-compose.yml").exists() ||
                    File(dir, "docker-compose.yaml").exists() ||
                    File(dir, "compose.yml").exists()
                ) {
                    return dir
                }
                dir = dir.parentFile
            }
            return File(System.getProperty("user.dir"))
        }
    }
}
