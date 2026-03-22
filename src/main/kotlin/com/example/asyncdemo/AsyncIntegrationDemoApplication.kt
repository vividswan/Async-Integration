package com.example.asyncdemo

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication
class AsyncIntegrationDemoApplication

fun main(args: Array<String>) {
    runApplication<AsyncIntegrationDemoApplication>(*args)
}
