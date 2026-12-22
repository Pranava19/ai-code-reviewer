# ai-code-reviewer

A minimal Spring Boot 3 application built with Maven and Java 21.

## Prerequisites

- Java 21+

## Running the Application

```bash
./mvnw spring-boot:run
```

On Windows PowerShell:

```powershell
.\mvnw.cmd spring-boot:run
```

The application starts on port `8080`.

## Endpoints

- `GET /health` — returns `ok`
- `GET /actuator/health` — Spring Boot Actuator health endpoint
Webhook integration test 
