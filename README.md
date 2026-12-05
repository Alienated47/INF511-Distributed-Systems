# INF511 Distributed Key-Value Store

A prototypical distributed Key-Value Store implemented in Java 21 using TCP/NDJSON communication, a 256-key capacity limit per node, and atomic JSON file persistence.

## Prerequisites
* **Java 21** (JDK 21)
* **Apache Maven 3.9+**

## Build & Test
Compile the project, run unit tests, and build the executable JAR:

```bash
mvn clean package