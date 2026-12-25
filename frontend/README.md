# PayFlow Frontend

The React application uses the Spring Boot API for registration, login, and
payment operations.

## Run locally

1. Start MySQL and configure the backend database credentials.
2. Set `JWT_SECRET_BASE64` to a Base64-encoded secret containing at least 32
   decoded bytes.
3. From the repository root, start the backend:

   ```powershell
   .\mvnw.cmd spring-boot:run
   ```

4. In this directory, install the dependencies if needed and start Vite:

   ```powershell
   npm install
   npm run dev
   ```

Open `http://localhost:5173`. The backend CORS configuration allows this
development origin. The API base URL defaults to `http://localhost:8080/api`;
set `VITE_API_URL` at build time to use another API base URL.

## Available checks

```powershell
npm run lint
npm run build
```

There is no frontend test script configured in `package.json`.

## Authentication and payments

Register, then log in to open the payment dashboard. The access token is held
only in React memory, attached as a Bearer token to protected requests, and
cleared on logout. Refreshing the page also clears the token.

The dashboard lists the signed-in user's payments, creates payments with an
idempotency key, shows payment details and attempt history, and offers
processing for pending payments and retries for failed or timed-out payments.
