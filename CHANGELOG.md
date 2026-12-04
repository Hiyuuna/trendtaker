# Changelog

Entries before v0.4.0 were reconstructed from the commit history.

## v0.4.0 (2026-12-04)

### Features

- Added a web UI in `web/`, built with React and TypeScript (Vite). It shows the repositories that gained the most stars in a day, with rank, stars, gain and growth rate, and the time of the last collection.

### Documentation

- Added a screenshot of the web UI and React and TypeScript to the stack in the README.

### Known limitations

- The web UI has only been checked on the dev server and is not deployed yet. There is no search page.

## v0.3.0 (2026-12-03)

### Features

- Discovery now reads more of the search results. It used to read only the first page (100 repositories), so few new repositories were found. It now reads up to 5 pages (500 repositories), configurable with `COLLECT_DISCOVER_PAGES`. (#6)
- Collection failures are recorded with their cause. Only the number of failures used to be kept. Each failed request is now stored in `collect_failures` with its stage (discover or track), repository ID, HTTP status code and error message.
- The last push time of each repository (`pushed_at`) is stored.
- Added a `search` command to the CLI.
- Added nDCG@10 and MRR@10 to evaluate search ranking.

### Improvements

- CLI tables now fit the terminal width. They used to be cut off arbitrarily, including the numbers. Rank and numeric columns are now never cut; the description and URL columns shrink or drop first, and repository names are shortened only when the table still does not fit.

### Fixes

- The CI image build no longer fails on HTTP 429 from Maven Central. The jar is built in a CI step that uses the Gradle cache, and the Docker image only copies the built jar.

### Operations

- Added a deploy script (`deploy/auto-deploy.sh`). Every 5 minutes it checks for a new image and deploys it, and rolls back to the previous image if `/status` does not respond. It does not deploy during the collection window (UTC 00:00 to 00:29).
- Added Kubernetes manifests in `k8s/`, checked on kind. The app used to start before MySQL and restart three times; an init container now waits for MySQL. (#8)

### Documentation

- Added the search evaluation guide (`docs/search-evaluation.md`).
- Removed the work-in-progress note from the README and updated the stack.

### Known limitations

- Search evaluation has the metrics and the criteria, but search quality has not been measured yet.
- Production runs on Docker Compose. The Kubernetes manifests have only been checked on kind.

## v0.2.0 (2026-12-01)

### Features

- Added repository search, `GET /search`. It uses Lucene BM25 over name, topics and description (weights 3:2:1) and factors star gain into the score. (#4)
- `GET /trending` takes a `date` parameter to show the ranking for a given day. The CLI has a matching `--date` option.

### Operations

- On every push to main, CI builds a Docker image and pushes it to GHCR. The server no longer builds; it pulls the image and runs it.

## v0.1.0 (2026-11-28)

### Features

- Finds repositories created in the last 30 days with at least 50 stars through the GitHub search API and stores them.
- Stores the stars, forks and open issues of tracked repositories every day in `repo_snapshots`.
- Collects automatically every day at UTC 00:05 and records each run in `collect_runs`.
- `GET /trending` returns the repositories that gained the most stars in a day.
- `GET /status` returns the version and the result of the last collection.
- Added a CLI that prints the ranking as a table in the terminal (`cli/`).

### Improvements

- An error on one repository no longer stops the collection of the others. When the API rate limit is hit, collection waits up to 15 minutes and continues.
- Repositories that gained no stars in 30 days are no longer tracked.
- Setting `GITHUB_TOKEN` raises the GitHub API rate limit.

### Security

- The manual collection endpoint (`POST /collect`) is enabled only with `COLLECT_MANUAL=true`. It is off by default.
- Removed the `/search` endpoint that passed any query straight to the GitHub search API.
- The local development MySQL port now listens only on 127.0.0.1.
- The production compose file does not expose the MySQL port.
- The container runs as a non-root user.
- Passwords and tokens are passed only through `.env`; the repository contains only `.env.example`.
- Added CodeQL code scanning.

### Operations

- Added the Docker image and the production compose file, and deployed to an Azure VM.
- The database schema is managed with Flyway migrations.
- CI runs the tests against a MySQL service.
