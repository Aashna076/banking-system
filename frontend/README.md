# Banking System Frontend

The React and Vite frontend provides the customer and administrator portals for the Banking Transaction Processing System. See the [root README](../README.md) for system architecture, database setup, backend startup, REST API documentation, and security configuration.

## Requirements

- Node.js and npm
- Spring Boot backend running at `http://localhost:8080`

## Tech Stack and Dependencies

- React 19 + React DOM (`react`, `react-dom`)
- React Router (`react-router-dom`)
- Lucide Icons (`lucide-react`)
- Vite 8 (`vite`, `@vitejs/plugin-react`)
- ESLint (`eslint`, `eslint-plugin-react-hooks`, `eslint-plugin-react-refresh`)

## Environment Configuration

The API client defaults to `http://localhost:8080/api`. To override it, copy [`.env.example`](.env.example) to `frontend/.env.local`:

```text
VITE_API_BASE_URL=http://localhost:8080/api
```

Never place database credentials, JWT secrets, or admin passwords in `VITE_` variables; those values are bundled into browser code.

## Development Setup

Run from `frontend/`:

```powershell
npm install
npm run dev
```

Open the Vite URL printed in the terminal (normally `http://localhost:5173`). The frontend sends JWT bearer tokens to protected endpoints; route guards complement, and do not replace, backend authorization.

## Available Scripts

| Script | Command | Description |
|---|---|---|
| Development server | `npm run dev` | Starts Vite dev server with hot module replacement |
| Production build | `npm run build` | Builds optimized static assets into `dist/` |
| Lint check | `npm run lint` | Runs ESLint (`eslint .`) across frontend JS/JSX files, excluding `dist/` |
| Helper unit tests | `node --test .\src\utils\pagination.test.mjs .\src\utils\reports.test.mjs` | Runs Node unit tests for pagination and report helpers |
| Preview build | `npm run preview` | Serves the production `dist/` bundle locally |
