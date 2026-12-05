# Contributing

Thanks for helping! This project is meant to be **easy to read and easy to run**, so contributions that keep it
that way are the most welcome.

## Getting started

1. Read the [README](../README.md) and [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md). They take about 15 minutes.
2. Follow [docs/SETUP.md](docs/SETUP.md) to run it locally.
3. Pick something from [docs/ROADMAP.md](docs/ROADMAP.md). Items marked **good first issue** are small.
4. For anything bigger than a bug fix, open an issue first so we can agree on the approach.

## Workflow

```bash
git checkout -b feat/short-description   # or fix/..., docs/..., refactor/...
cd backend && ./mvnw test                   # must stay green
git commit -m "feat: add loan renewal endpoint"
```

- Commit messages follow [Conventional Commits](https://www.conventionalcommits.org): `feat:`, `fix:`, `docs:`,
  `refactor:`, `test:`, `chore:`.
- One topic per pull request. Explain **what** changed and **why**, and how you tested it.
- Update [docs/API.md](docs/API.md) when you add or change an endpoint, and the other docs when behaviour changes.

## Code guidelines

| Do | Don't |
|---|---|
| Keep controllers thin. Put rules in services | Call repositories from controllers |
| Return DTOs | Return JPA entities (they leak fields such as password hashes) |
| Throw `BadRequest`, `NotFound`, `Conflict`, ... exceptions | Return `200` with `{success: false}` |
| Put new business numbers in `application.properties` | Hard-code limits, emails or URLs |
| Use `@Transactional` + `findByIdForUpdate` when changing stock or fines | Read-modify-write without a lock |
| Publish SQS events with `afterCommit` | Send emails inside the transaction |
| Guard admin endpoints with `@PreAuthorize("hasRole('ADMIN')")` **and** add a case to `SecurityWebTest` | Rely on the frontend to hide buttons |
| Add tests next to the existing ones (`FineServiceTest` is a good template) | Need MySQL, Redis or AWS in unit tests |
| Mask phone numbers in logs | Log OTPs, passwords, tokens or SMS text |

New endpoints go under `/api/v1/<plural-resource>`. Use `PATCH` for partial updates and `POST /{id}/<action>`
for actions (for example `POST /issues/{id}/return`).

## Never commit

- `local-secrets.properties`, `.env`, AWS keys, JWT secrets, SMS credentials;
- `db-backups/` (they contain personal data);
- real personal data in tests: use `@test.local` emails and fake numbers.

## Reporting bugs

Open an issue with the steps to reproduce, the expected vs actual result, and the relevant log lines (remove
secrets). For **security** problems, follow [SECURITY.md](SECURITY.md) instead of opening a public issue.
