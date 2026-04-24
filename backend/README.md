# Backend

Java 17 + Maven Spring Boot backend that matches the current frontend contracts for:

- `/chat/sessions`
- `/chat/sessions/{id}/messages`
- `/chat/sessions/{id}/messages/stream` (SSE)
- `/study-plan`
- `/study-plan/tasks`
- `/study-plan/milestones`
- `/check-ins`

## Local run

Preferred startup commands:

### Windows PowerShell

From the repository root:

```powershell
.\backend\start.ps1
```

### Windows CMD

From the repository root:

```bat
backend\start.cmd
```

These scripts prefer the bundled Apache Maven under `.tools/apache-maven-3.9.9/` and avoid broken global `mvn` shims.

If you have a real Apache Maven installed and available on PATH, you can still run from `backend/`:

```bash
mvn spring-boot:run
```

The app starts on `http://localhost:3000`.

## Frontend compatibility

- Non-stream responses use `{ success, data?, error?, meta? }`
- Chat/session/message IDs are strings
- Chat timestamps are epoch millis numbers
- Stream events are `start`, `chunk`, `complete`, `error`
- CORS is enabled for `http://localhost:5173`

## Storage

- Default profile uses file-based H2 with MySQL compatibility mode for easy local startup
- Flyway migrations create the schema
- `mysql` profile is included for local MySQL testing:

```powershell
.\backend\start.ps1 -Dspring-boot.run.profiles=mysql
```

Or, from `backend/` with a real Maven installation:

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=mysql
```

Adjust `src/main/resources/application-mysql.yml` as needed.

## Tests

```powershell
cd backend
..\.tools\apache-maven-3.9.9\bin\mvn.cmd test
```

## Demo identity seam

This MVP uses a seeded demo user instead of full auth. All persisted business records still carry `userId` ownership in the database.
