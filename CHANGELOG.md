# Changelog

## Unreleased

### Features

- Released the macOS app (1.0) on the [Mac App Store](https://apps.apple.com/kr/app/trendtaker/id6844363019?mt=12) on 2026-12-29. It is a free menu bar app for macOS 12 or later, built with Tauri 2 (Rust), in Korean and English. The rankings come from trendtaker.dev.
- The macOS app keeps the daily top 5 in the menu bar and shows how saved repositories moved since yesterday.
- The macOS app sends a notification when a saved repository enters the top 100 or climbs sharply, or when a new repository matches a followed language or keyword.
- The macOS app keeps the last downloaded rankings, so they can be read offline.
- Added a line above the daily ranking that says whether the day is busier than usual (`/chronicle/heat`). It compares the stars gained by the top 10 with the median of the previous 14 days: 20% or more above is busy, 20% or more below is quiet. It is computed once after each collection and kept in memory. Nothing is shown when fewer than 7 earlier days are recorded.
- Added a calendar to each month in the Index tab. Each day is shaded by the same measure, and picking a day lists its top 10, with repositories that were not there the day before marked NEW.

### Improvements

- Earlier picks are now shown eight at a time with page buttons, instead of all of them in one long list.
- Rankings that are not cached are now computed one at a time. Each one reads thousands of repositories, so asking for several past days at once used to load all of them into memory together. A request that waits more than 10 seconds gets a 503.
- `/status/untracked` is now computed once per collection. It used to read every stored repository with its topics on each request. Rising, topics, owners, languages and the repository catalog are also computed once when several requests arrive while the cache is empty.
- A ranking request is turned away with a 503 right away when 15 others are already waiting, and a language that no repository uses returns an empty list without computing anything. The app now uses at most 50 request threads (was 200) and waits at most 10 seconds for a database connection (was 30).
- Requests for the same ranking that arrive together now share one computation. The language and dates used to filter candidates are read once per collection, not again for every ranking. With 10,000 generated repositories and 100 clients at once right after a restart, the slowest 1% of requests went from 21.7 to 2.2 seconds.
- The main rankings are computed when the app starts, not only after a collection, so the first visitors after a restart do not wait for them. This includes the 30 days of ranks that every repository page reads.
- Starting the app takes about 13% less CPU, because class metadata no longer triggers full garbage collections early.
- Cached rankings are limited by how many repositories they hold (10,000), not by how many responses. 500 responses of 100 repositories each could take about 43 MB.
- A collection reads repositories 200 at a time instead of keeping all of them in memory until it ends. The search index and the repository catalog are also built in parts.
- Sorting the monthly ranking by hot reads daily star counts 500 repositories at a time. It used to hold about 200,000 rows in memory for one request.
- Collected repositories are saved 50 at a time in one transaction. Search results are saved one page at a time. Collecting 1,500 repositories went from 3,032 commits to 64. If one of them cannot be saved, only that one is recorded as failed.
- The number of open connections to the app is limited to 400. Database reads stop after one minute, and a connection that does not answer is closed after five.
- `/trending/languages` and `/picks` now share one result for every `limit`.
- If the app stops answering even for static files for 20 minutes, the watchdog restarts it once. It does not restart the app when only the database is down, because cached rankings keep working.
- Repository names are now indexed. Opening a repository, its history or insights, and the saved list used to scan the whole table.
- `/repos/{owner}/{name}/insights`, `/status/days` and `/trending/rising` now share one result per collection. Insights used to read two full days of snapshots for every repository.
- Search suggestions use about a quarter of the memory they did (46 MB to 11 MB with 10,000 generated names).
- At most two passwords are hashed at a time. Each hash needs 19 MB, so many sign-ins at once could use up the heap.
- Request bodies over 64 KB are rejected before they are read. The largest normal request, 200 saved repositories, is about 29 KB.
- Scheduled jobs now have two threads. With one, per-minute metrics and visitor counts were not saved while a collection was running.
- The ranking table tries once more after about 3 seconds when a request fails, and retries are spread out so that browsers do not all come back at the same moment.
- An alert is sent to Slack when the daily AI summaries or the weekly AI report could not be written after every retry, at most once a day for each. Before, the failure was only in the log and the page just showed numbers.
- The watchdog alerts when no finished backup file is newer than 26 hours. A failed backup already sent an alert, but one that never started or was killed did not.

### Fixes

- A day whose collection was cut off is no longer shown. After a restart in the middle of a collection, the ranking used to be computed from the few repositories collected so far. The previous day stays until the collection finishes.
- A collection missed because the app was down at that time now runs at the next retry time. That day used to have no data at all.
- Limits on sign-in attempts, feedback and repository requests now hold when requests arrive at the same moment, and addresses in the same IPv6 /64 network count as one. An account keeps its 20 most recent sessions.
- Saving the list of repositories from two devices at the same moment no longer fails with a 500, and the limit of 200 holds.
- Requesting a repository while GitHub is not answering now asks to try later instead of returning a 500.
- Control characters are removed from feedback.
- Backup verification now also covers the weekly AI reports and the chronicle.
- The "Data as of" date at the bottom of the page now matches the day of the ranking while a collection is running.
- Paths with a semicolon are rejected, and a manual collection can only be started from the server itself.

## v0.9.0 (2026-12-27)

### Features

- Added streak badges (`/trending/streaks`). A repository that stays in the daily top 10 or top 100 by star gain (at least 10 stars that day) for 5 days or more gets a badge such as "Top 10 7일째". After a streak ends, the badge stays dimmed for 5 days. Days with no collection are skipped and do not break a streak.
- Added AI summaries of why the daily top 5 and the daily picks are rising (`/ai/summaries`), off by default (`AI_ENABLED`). After each collection, up to 8 repositories are sent in one request to Gemini by default, through its OpenAI-compatible endpoint, so another provider can be used by changing the URL. The model gets only values computed from the database and GitHub, and must name the values each sentence relies on; a summary that names anything else is dropped. A failed request is retried once and then sent to a fallback model; if that also fails, that day shows numbers only. A daily pick's summary stays hidden until the pick opens.
- AI summaries are also written in English and shown in the EN view. Summaries made before this change get English the next time summaries run, once.
- Added a weekly AI report (`/ai/weekly`), shown above the weekly ranking. Once a week, after the first collection on or after Monday, the weekly top 5 by star gain each get one paragraph on why they rose. Every number of three or more digits in a paragraph must be in the data sent for that repository; if fewer than three paragraphs pass, the report is dropped. A report older than 13 days is not shown.
- Added an Index tab (도감), backed by a chronicle API (`/chronicle`, `/chronicle/{month}`, `/chronicle/dex`). After each collection the daily top 10 is saved as it was, a few rows a day, because stored rankings are deleted after 40 days and older months could not be computed again. A month becomes a chapter (the daily No.1, repositories first seen that month, the longest stayers, languages and topics, and that month's weekly reports), and the index lists every repository that has reached the daily top 10. Past days are filled only where a stored ranking remains. A month or the full list can be opened by address (`#chronicle/2026-12`, `#chronicle/dex`).
- Repositories first collected inside a period are now ranked in the weekly and monthly rankings, by their gain since the first snapshot in that period. They used to be left out for lack of a snapshot on the comparison day. The response carries `trackedDays`, and the web shows how many days the gain covers.

### Improvements

- After each collection empties the caches, the server computes the first page of the daily ranking and the streaks right away, so the first visitor no longer waits for them. Streaks are computed once even when several requests arrive while the cache is empty.
- AI summaries are also generated when the app starts, so a restart or deploy after the day's collection no longer leaves that day without summaries. Repositories already summarized that day are skipped.
- Rankings no longer load whole repository entities with their topics. Filtering, language counts and owner rankings read only the columns they need.
- Comparison snapshots are read by date in one query, and the latest snapshot per repository before a date is found with one grouped query instead of one subquery per repository. Weekly and monthly rankings, owners, keywords and rising repositories got faster with it.
- Ranking candidates (star gains between two days) are stored after each collection and read from the database, so restarts and empty caches no longer recompute them from snapshots. Rankings computed on request are stored too.
- The web reloads keywords, owners, AI summaries and streaks after 5 and 15 seconds when a request fails, instead of hiding them.
- Topics that mean the same thing are merged before grouping: plurals (`agent`, `agents`), hyphen differences (`self-hosted`, `selfhosted`) and an `ai-` prefix (`ai-agents`). Only spellings that actually appear together are merged, and groups and keyword rankings use the same name.
- AI summaries keep going for a repository that rises several days in a row. The model also gets its last summary with how many days ago it was written, the previous day's gain and the length of the current streak. A stored "no clear reason" summary is written again when the repository has a description or a README.
- The mobile view shows rising repositories above the most starred ones, keeps a long name and its save button on one line, and shows the badge hints as text when a row is opened.
- The web sends only the repository that was saved or removed (`POST /me/saved/add`, `/me/saved/remove`) instead of the whole list. A tab left open on one device no longer deletes what another device saved, along with its note.
- A repository already known to the collector gets its new description, language and topics when a search returns it again.
- When GitHub returns incomplete search results, a short page is no longer taken as the last one and the next page is requested. The number of incomplete pages is logged.
- A repository is marked as rising only when the rise is recent: the last 30 days are checked and one of the last 7 days must be above its usual gain.

### Fixes

- A repository that was not collected for several days no longer shows all those days as one day's gain. The gain is scaled to the length of the period in rankings, rising repositories, daily picks, the saved-list feed and the numbers sent for AI summaries.
- Search no longer shows 0 stars for a repository that was skipped on the latest collection day; its last known star count is used. Repositories gone from GitHub are left out of search and similar repositories.
- While a day's first collection is still running, rankings, rising repositories, streaks and the saved-list feed use the last finished day instead of a half-collected one.
- AI summaries and the weekly report are not written after a collection that failed for many repositories or stopped on a rate limit, the same rule the daily pick uses.
- The web attaches AI summaries only when they are for the same day as the ranking on screen.
- A topic group and its repository count could use two different spellings of the same topic. Both now take the name from one place.
- Wrong passwords on account deletion are limited the same way as on login.
- Weekly feed entries keep the same id within a calendar week. The id used the period's end date, which moves every day, so feed readers showed every entry as new each day.
- An approved repository request that keeps failing is marked `failed` after three tries instead of being retried every five minutes forever. It can be approved again.

### Operations

- The app's memory outside the Java heap is capped (`MALLOC_ARENA_MAX=2`, metaspace, code cache, direct memory and thread stacks). In a comparison with the production image, resident memory went from 442 MB to 382 MB. The app and MySQL had been pushed into swap, which made even one-row queries take about 2 seconds.
- Added an OpenSSF Scorecard workflow that rates the repository's security settings on every push to main and once a week, and uploads the results to code scanning.
- After a deploy, the deploy script requests the first page, owners, keywords, streaks and AI summaries one by one to fill the caches.
- MySQL memory limits for a 1 GB server: temporary tables 64 MB, log buffer 16 MB, 30 connections.
- Discovery search windows can be set with `COLLECT_DISCOVER_WINDOW_DAYS`.
- Added optional thinning of snapshots older than 120 days to one per week, off by default (`SNAPSHOT_THIN`).
- Automatic deploys wait while a collection is running, and log free memory and swap before and after a deploy. A collection record stuck in the running state does not block deploys forever.
- The watchdog also watches memory: free memory, swap use and the rate of reading back from swap. It alerts only when a limit is passed twice in a row, since a deploy or a collection raises them for a short time.
- An image built from an older commit still gets the `latest` tag when every later commit on main changed only documentation. Before, a failed build followed by a documentation-only commit left no commit that could get `latest`, so the server kept the old version while every check was green. The alert for a skipped `latest` now says how to rebuild.

## v0.8.0 (2026-12-13)

### Features

- Added repository insights (`/repos/{owner}/{name}/insights`): unusual star days (modified Z-score above 3.5), a 14-day trend slope, an exponentially weighted average, a next-day estimate, the day a rise started (CUSUM), percentile among tracked repositories, similar repositories by topics and likely mirrors. It also lists a recent gain seen after a long skipped period.
- Added search suggestions by repository name (`/search/suggest`) and spelling suggestions when a search has no results.
- Added a topic feed (`/feed.xml?topic=`): this week's top repositories with that topic.
- Added collection history (`/status/runs`): the last 14 runs with failure rates, durations and how many repositories were already captured earlier that day.
- Ranking items include the language, topics and description, so a preview needs no extra request.
- The daily pick API includes the stars gained in the 7 days after a repository was picked.
- Three repositories are picked each day instead of one. The first is shown right after collection and the next two open 6 and 12 hours later (`slot`, `visibleFrom`).
- Added saved repositories. The ♡ button in the rankings, search, detail view and daily pick saves a repository in the browser, without starring it on GitHub. The Saved tab shows each saved repository's stars, gains over a day and 7 days, and today's rank (`POST /saved`). The list is sent in the request body so it does not appear in access logs, the response is not cached, and nothing is stored on the server. A link copies the list to another device.
- Repository topics moved from a JSON column to a `repo_topics` table (one row per topic, in GitHub's order), so topics can be counted with SQL. The `V12` migration copies existing topics and drops the JSON column.
- Collection also stores each repository's license, owner type, homepage, default branch and whether discussions are enabled, and the repository size in each snapshot.
- The star chart in the detail view shows the period before collection started as a dashed line, estimated from when GitHub users starred the repository. A scheduled job reads up to 20 evenly spaced pages of each repository's stargazer list and stores the estimate apart from collected snapshots (`star_history`). It is off by default and is turned on with `BACKFILL_CRON`.
- The Saved tab can be sorted by save order, today's gain or 7-day gain, and shows how many saved repositories are in today's ranking.
- Added optional accounts, off by default (`AUTH_ENABLED`). Signing up needs only a username and a password, with no email. Passwords must be at least 15 characters by default (NIST SP 800-63B), with no composition rules, and common passwords or passwords that contain the username are rejected. Passwords are stored as Argon2id hashes and login tokens as SHA-256 hashes. Logged-in users keep their saved repositories in their account, and the first login asks whether to add the list saved in the browser. An account can be deleted at any time, together with its saved list.
- Logged-in users can change their password, which logs out every other device, and can see their logged-in devices by login date and last use, then log out one or all of the others. No browser or IP details are stored.
- Saved repositories can have a private note of up to 500 characters. Notes are kept in the browser and, when logged in, in the account, and are deleted with the saved repository.
- Added a Community tab with notices, a form for suggestions, bug reports and questions, and a form to suggest a repository to track. Messages are read only by the operator; when a sender allows it, the message and its answer appear in a public Q&A once answered. Suggested repositories are checked on GitHub and, once approved, are tracked and ranked by the same rule as every other repository. Notices, answers and approvals are managed only with a server script (`deploy/community.sh`); there is no admin page on the web.
- The footer shows how many people are viewing the site, and how many of them are logged in, when at least 5 tabs are open (`PRESENCE_PUBLIC_MIN`). Each tab sends a random ID once a minute; IDs stay in memory, and only the daily number of tabs and the peak are saved (`/status/visitors`).
- Added this week's keywords, the most common topics in this week's top 100, with the change from last week (`/trending/topics`).
- Added Most Starred and Rising Stars, owners ranked by total stars and by this week's gain (`/trending/owners`). Organizations can be hidden.
- Added a data view, opened with a small `data` button at the right end of the tabs. It shows tracked repositories over the last 90 days, their languages, new repositories found in each run, when each run started and how long it took, why repositories were missed in the last collection (resting, failed, rate limited or gone), and recent runs (`/status/days`, `/status/untracked`). Repository names are not included.
- A search with no results explains that the repository may not be tracked yet and links to the repository suggestion form.
- Clicking a repository name opens the detail view instead of GitHub; Cmd, Ctrl or middle click still opens GitHub in a new tab. The detail view shows the owner, account type, age, license, ranks by period and growth rate.

### Improvements

- On days when the daily pick is held, collection runs again at 01:05, 02:05 and 03:05 UTC and fetches only the repositories that failed. The failure rate is counted over the whole day, also after a restart.
- Added an index on snapshot date and repository.
- Repository requests send the previous ETag, so unchanged repositories come back as 304 and do not count against the hourly limit.
- When the API limit stops collection early, repositories with larger recent gains go first, and one in three places goes to the repository that has waited longest. Recent gains are scaled to 7 days.
- Skipped inactive repositories are checked again once a week.
- Transient GitHub errors (5xx, timeouts) are retried once after a short random wait, during discovery and tracking.
- API responses are cached by browsers for 5 minutes (`/status` is never cached) and answered with 304 when unchanged (ETag). Hashed web assets are cached for a year.
- Spelling suggestions stop computing edit distance once it exceeds the limit, and name suggestions take the highest weights first instead of sorting every match.
- Request value checks shared by several controllers are in one place.
- Slack collection messages show the elapsed time and how many repositories were already captured.
- Separators in the web UI are commas instead of middle dots.
- Trending topic groups no longer merge into one or two large groups. Grouping linked repositories that shared two topics, so broad topics such as `ai` and `llm` chained most AI repositories into a single group. Now broad AI topics, topics on more than half of the top repositories and unrelated topics such as `hacktoberfest` are not used, and each repository joins only one group, starting from the topic that covers the most remaining repositories (up to 12 groups).
- On wide screens, keywords, Most Starred and Rising Stars sit beside the rankings. Gains and rank changes use the theme colors. Search examples come from this week's keywords, and repositories created within 30 days are marked.
- CI gives Gradle and the Kotlin compiler 2 GB of memory. CodeQL analysis had been failing with out-of-memory errors.
- The first view of a repository's detail is faster. Rank tables and the repository list used for similar repositories are cached until the next collection instead of being read again for each repository.
- Approved repository suggestions are picked up every 5 minutes instead of every hour.
- On phones, the ranking shows three columns, and tapping a row shows the rest.
- Large numbers in the English UI use k and M.
- The Search and Community tabs have small icons.
- On phones, the `data` button sits next to Repo of the day so it is visible without scrolling the tabs.

### Fixes

- Collection failure records older than 90 days are deleted after each collection.
- Slack messages no longer end with an empty `()` when only some repositories failed.
- Repository paths made only of dots are rejected.
- `.env.example` now comments out settings that have defaults. An empty value replaces the default and could stop the app from starting.
- The web app builds on case-insensitive file systems such as macOS. `Saved.tsx` and `Account.tsx` were renamed so that no two files differ only by case.

### Operations

- The image job sends a Slack message saying whether the new image was tagged `latest` (needs the `SLACK_WEBHOOK_URL` secret in GitHub).
- Slack messages are split into a log channel (completed collections, deploys, backups, daily picks) and an alert channel (failures, rollbacks, held picks). `SLACK_ALERT_WEBHOOK_URL` sets the alert channel; without it, alerts go to `SLACK_WEBHOOK_URL`.
- The daily pick sends a Slack message listing the picked repositories.
- Added a watchdog script (`deploy/watchdog.sh`) that runs outside the app. It alerts once when `/status` has not responded twice in a row, when the data is stale, or when disk usage reaches 85%, and again when each recovers.
- Server cron entries (deploy, backup, watchdog) are kept in `deploy/cron/`. `deploy/install.sh` installs them, creates the state folders and restricts the permissions of the `.env` files. It shows the difference instead of overwriting an entry that was changed on the server.
- `.env.example` lists every setting the server reads, grouped by file. The retry collection time can be set with `COLLECT_RETRY_CRON`.
- MySQL records queries slower than 0.5 seconds in `mysql.slow_log`, and `deploy/slow-queries.sh` groups them by shape with counts, average and maximum time. The MySQL container must be recreated once to apply it.
- Added an optional Metabase setup (`compose.metabase.yaml`) that listens only on localhost, with its image version set by `METABASE_TAG`. A script creates a read-only MySQL user that can read only the service tables, not the account tables (`deploy/metabase/create-reader.sh`), and SQL questions cover data volume, collection runs, data quality and slow queries (`deploy/metabase/questions.sql`).
- Backups uploaded to R2 are encrypted with age when `BACKUP_AGE_RECIPIENT` is set. Only the public key is kept on the server, and `scripts/restore-test.sh` decrypts them with the private key on the machine that runs it.
- The app saves request counts, 4xx and 5xx errors and p50, p95 and p99 latency per API group every minute, along with JVM heap, GC time, CPU, disk space, threads and database pool usage. Minute data is kept for 7 days and then rolled into hourly data kept for 90 days; resource data is kept for 30 days.
- Added views with only counts for members, sign-ups and community messages, so the read-only Metabase user can chart them without reading account tables, and 10 more Metabase questions for visits, members, traffic and server resources.
- A Slack message every morning (08:03 KST) sums up the previous day: visits, new members, API requests and errors, the slowest minute's p99, cache hit rate, unanswered messages, pending repository suggestions and the last collection.
- The app container runs in UTC explicitly.
- Added `/status/caches`, which shows hits, misses, hit rate and size for each in-memory cache since the server started.
- Added a k6 load test (`scripts/load-test.js`) that ramps up to 200 concurrent users over the main APIs and fails when p99 latency reaches 500 ms or the error rate reaches 0.1%.
- Added `deploy/nginx-sync.sh`, which compares the server's Nginx config with the one in the repository and can apply it with a backup and a syntax check.
- Each collection run records how many GitHub requests it made and how many came back as 304 (`V21` migration, shown in `/status/runs`).
- A Slack message is sent when a new repository is suggested.
- The Nginx config in the repository has the same CSP as the server.

## v0.7.0 (2026-12-09)

### Features

- Added a repository detail view (`/repos/{owner}/{name}`): today's, this week's and this month's rank, a star chart and daily ranks for the last 30 days.
- Trending topics now show how many top 100 repositories had each topic last week compared with this week.
- Added a display language switch (KO, EN, KO/EN) to the web UI. The choice is saved in the browser.
- Added a new repos filter to the rankings (`new=true`): only repositories created within the last 30 days are ranked, and previous ranks are compared within the same filter.
- Added a weekly language ranking (`/trending/languages/weekly`): how many of this week's top 100 repositories use each language, compared with last week. It is shown above the trending topics.
- The repository detail view lists up to 5 repositories from the same topic group this week (Trending together).
- Added a small theme button next to the language switch. It switches between light and dark in one click, follows the system setting until it is used, and the choice is saved in the browser.

### Improvements

- Ranking results are cached in memory and cleared after each collection.
- The hot sort reads only the columns it needs instead of whole snapshot rows.
- Each ranking sort is now a separate strategy class.
- The build version comes from git tags, so `/status` shows the deployed commit.
- The monthly view shows how many days of data it actually covers until 30 days are collected.
- Only the latest search request updates the results, so a slow earlier response no longer replaces them.
- The star chart spaces points by date, so gaps in collection are drawn to scale.
- `/status` now reports the latest data date, the last successful collection time and whether the data is stale (no successful collection for 26 hours). The footer shows a delay notice when it is stale.
- Collection reads snapshots in batches instead of one query per repository.
- Repository detail results are cached and cleared after each collection.

### Fixes

- The daily pick is held when more than 5% of repositories failed to collect, and is picked after a later collection passes.
- GitHub requests time out (10 s to connect, 30 s to read), so a stalled response no longer blocks collection.
- The search index is rebuilt after manual collections too.
- Collection runs left as running by a restart are closed as failed on startup.

### Operations

- The site is served over HTTPS.
- Backups, deploys and collections send Slack notifications.
- CI and the image build are skipped when only Markdown files or `docs/` change.
- CI can also be run by hand from the Actions tab, so an image that was not tagged `latest` can be rebuilt without a new commit.
- The restore rehearsal exits with 2 when the backup was restored but row counts could not be compared (no `.counts` file), so an unchecked restore is no longer reported as success. `ALLOW_NO_COUNTS=1` allows it for old backups.
- After a rollback, the deploy script checks that `/status` responds with the version that was running before the deploy, and reports a failed restart or no response separately.

### Security

- The container runs as a non-root user with a read-only filesystem, no Linux capabilities and `no-new-privileges`.
- Nginx sends security headers (HSTS, `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`, CSP) and hides its version.
- The MySQL health check no longer needs the password.
- Request values are normalized before caching (`limit`, future dates), so changing them no longer bypasses the cache.
- Search languages longer than 50 characters and repository paths longer than GitHub allows are rejected.
- The CLI removes terminal control characters from repository descriptions before printing.
- A warning is logged when no GitHub token is set.
- CI uses read-only token permissions by default, pins Actions to commit hashes, scans the image for vulnerabilities, checks shell scripts with ShellCheck and has job time limits. CodeQL now also covers TypeScript and workflow files.
- In Kubernetes, only the app pod can connect to MySQL.

## v0.6.0 (2026-12-06)

### Features

- Added this week's trending topics (`/trending/topics`) and a tab for them in the web UI. Repositories in the weekly top 100 that share at least 2 topics are grouped with Union-Find, and each group is named after its most shared topic.
- Watch counts (`subscribers_count`) are now collected. GitHub's `watchers_count` equals the star count, so it is not used. The `V6` migration adds a nullable `watchers` column, so older snapshots have no value.
- Added two sort options: issues gained (`sort=issues`) and interest (`sort=interest`). Interest adds a watch bonus to stars gained. The bonus is the watch gain times the ratio of stars to watches across ranked repositories, capped at the stars gained.
- Added a language filter (`/trending?language=`) and a language list (`/trending/languages`). Rank changes are compared with the previous period's ranking in the same language.
- Added an Atom feed of the weekly ranking (`/feed.xml`), linked from the web UI footer and discoverable from the page header.
- Added a hot sort (`sort=hot`). Each day's star gain in the period is weighted from 2 on the first day to 5 on the last, so recent gains count more. (#18)
- Repositories with no push in the last 90 days are left out of the ranking. Repositories without a push time are kept. (#18)

### Improvements

- The ranking keeps only the top entries with a Top-K heap instead of sorting every repository. (#19)
- Search queries longer than 100 characters are rejected with 400.

### Fixes

- Restored the executable bit of `deploy/backup.sh` and `scripts/restore-test.sh`, which had been lost in an earlier commit.

### Operations

- Added an Nginx reverse proxy configuration (`deploy/nginx/trendtaker.conf`): HTTPS, HSTS and per-IP rate limiting.
- Backups are also uploaded to Cloudflare R2 with rclone. Each backup now has a `.counts` file with the row count of each table.
- Added a restore rehearsal (`scripts/restore-test.sh`). It downloads the latest backup from R2, restores it into a temporary MySQL 8.4 container and compares the row counts with the `.counts` file.
- Added Dependabot for Gradle, npm, Docker and GitHub Actions, checked monthly. Kotlin 2.4.30 and later is ignored until CodeQL supports it. (#20)

### Other

- Updated GitHub Actions (actions/setup-node 6 to 7, #21) and Gradle dependencies (#24).

### Known limitations

- Older rclone versions fail R2's check after each upload. Use a recent official rclone release.

## v0.5.0 (2026-12-04)

### Features

- Added weekly and monthly rankings next to the daily one, with rank changes (▲▼, NEW) compared with the previous period.
- Added sort options to the ranking: stars gained, growth rate (only for repositories with at least 100 stars) and forks gained.
- Added rising detection (`/trending/rising`). A repository is rising when its recent daily star gain is at least 20 and at least 3 times its usual daily gain over the previous 7 days.
- Added a search page with a ranking comparison. It shows text-only (BM25) results next to BM25 + star gain results, with rank changes between the two.
- Added a star history chart for each repository (`/repos/{owner}/{name}/history`), opened from the trend, rising and search cards.
- The server now serves the web UI.

### Fixes

- Repositories blocked by GitHub (HTTP 451, or 403 "Repository access blocked") are skipped like deleted repositories instead of being counted as failures, so a run no longer ends as PARTIAL because of them. (#9)

### Documentation

- Added a search evaluation (`docs/search-evaluation.md`, `eval/`). 15 queries were judged by 7 AI models and combined by median. nDCG@10 was 0.916 for BM25 only and 0.913 with star gain.
- Rewrote the search evaluation summary in plain words and replaced its charts with images and text.
- Updated the README screenshot and added a feature list and links to the docs.

### Operations

- Added a daily MySQL backup (`deploy/backup.sh`). A dump is kept only after it passes gzip, completion and table checks, and backups older than 7 days are removed. (#12)

### Other

- Replaced the icon and added it to the web header.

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

- Added a deploy script (`deploy/auto-deploy.sh`). Every 5 minutes it checks for a new image and deploys it, and rolls back to the previous image if `/status` does not respond. It does not deploy while collection is running.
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
- Collects automatically every day and records each run in `collect_runs`.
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
