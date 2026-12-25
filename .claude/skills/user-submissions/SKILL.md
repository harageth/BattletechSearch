---
name: user-submissions
description: Use when changing the feedback form (/feedback), the "Report a problem with these results" and "Tell us" links, the submission table, its rate limit and honeypot, or the /actuator/submissions admin endpoint. Holds the user's decisions and what's left before the site is public.
---

# User submissions (the feedback form)

Visitors report wrong search results, or ask for a search the site doesn't understand yet (user, 2026-11-27).

## Decided (user, 2026-12-11)

- **Stored in the database**, the `submission` table (`V3_30`): kind, the search as typed, message, status, created time. **Nothing about the visitor**: no IP address, no email, no account. Not GitHub issues (public) or email (needs SMTP on the server).
- **Fields:** kind (`model/SubmissionKind`: wrong results, new search, other), the search (optional, filled in from the link), the message (required). No contact email.
- **Spam:** a honeypot field (`leaveEmpty`, off screen, `aria-hidden`, not focusable; not a name like `website` or `email` that autofill might fill in for a person; a bot that fills it is thanked and nothing is saved or counted) and a rate limit (`services/SubmissionLimiter`: 5 per visitor an hour, 100 an hour in all, counted in memory only). No captcha or other outside service.
- **Where it's linked:** under the results ("Report a problem with these results", kind wrong results) and under a search that doesn't parse ("Can't search for what you need? Tell us", kind new search), both with the search filled in; and "Feedback" in every page's footer (`fragments/footer.html`).
- **Reading them:** on the localhost-only management port, `GET /actuator/submissions` (new ones, oldest first; `?status=DONE` for the rest) and `POST /actuator/submissions/{id} {"status": "DONE"}`.

## How it works

- `web/FeedbackController`: `GET /feedback?query=&kind=` (a bad kind falls back to wrong results; the search is cut to 500), `POST /feedback` (checks, then the limit, then saves; redirects to `/feedback/thanks?query=`, which links back to the search). A problem redisplays the form with what was typed: 400 for a missing or bad field, 429 over the limit. Lengths match the columns (`SubmissionService.QUERY_LENGTH` 500, `MESSAGE_LENGTH` 2000); the page sets the same `maxlength`.
- **Cleaning what was typed** (`FeedbackController.clean`): CRLF becomes LF before the length check (browsers send a textarea's line breaks as CRLF, but `maxlength` counts one), and other control characters are dropped (Postgres can't store a NUL in text; it failed the save after the limiter had taken the place).
- **Post size:** `server.tomcat.max-http-form-post-size` is 64KB (the longest fields URL-encoded are under 23KB). A bigger post reaches the controller with no fields and gets "pick what it's about".
- `created_at` and `status` are set in Java: Hibernate inserts every column, so the table's defaults only cover rows written by hand.
- Tests: `FeedbackControllerTest` (real table; each test sends from its own address, since the limiter is shared by the app), `ForwardedAddressTest` (the limit behind the ingress: a real Tomcat with `server.forward-headers-strategy=native`), `SubmissionLimiterTest` (moved clock), `AdminEndpointsTest.listsSubmissionsAndMarksThemRead`.

## Before the site is public

- **Behind a reverse proxy** every visitor would have the proxy's address and share one limit of 5 an hour. The Kubernetes deployment sets `SERVER_FORWARD_HEADERS_STRATEGY=NATIVE` (k8s/base/deployment.yaml), so Tomcat takes the address from `X-Forwarded-For`, trusted only from private addresses. Any other deployment behind a proxy needs the same.
- No CSRF token (there's no Spring Security): another site could post to the form, but only within the same limits.
- The limits restart with the app, and aren't shared between several instances.
- **One script can close the form for an hour** by sending 100 valid reports (the cap for everyone), since the per-visitor limit is per address. Accepted for now (reviews, 2026-12-11).
- **DNS rebinding** could let a web page reach the localhost management port (all admin endpoints, `import` included) while the app runs on the admin's machine: Actuator doesn't check the Host header. Found by the review of this form (Haiku, 2026-12-11); not fixed, applies to every admin endpoint.
