# WakAlrm

WakAlrm is a social alarm platform where users join shared groups with friends, classmates, or colleagues and set their own wake-up alarms. When an alarm rings and a user does not wake up on time, the group is notified and can see live wake-up statuses on the group board.

## Main Rules

- Friends cannot nudge or call anyone before their scheduled alarm time (prank alarms are blocked on the server).
- Once someone oversleeps, group members can send a short custom audio clip uploaded to the platform (subject to a cooldown).
- If a user keeps oversleeping for more than 5 minutes, friends who are already awake unlock an emergency call option using the phone number saved on the user's account (opt-in only, never exposed in regular group APIs).
- Turning off an alarm requires completing a short wake-up puzzle (quick math, 4x4 mini-sudoku, or a memory sequence). Audio pauses while solving, and 2 minutes of inactivity reverts the status back to oversleeping.

## Tech Stack

- **Backend:** Java 25, Spring Boot (REST API, JWT auth, WebSocket STOMP, background scheduler worker)
- **Client:** Native Android app (with a Demo / Time-Warp panel for testing and live presentations)
- **Database:** PostgreSQL 16 with Flyway SQL migrations (3NF schema in `schema.sql`)
- **Backing Services:** Redis (nudge cooldowns and Pub/Sub), MinIO (S3-compatible storage for custom audio via presigned URLs)
- **Containers and Cloud:** Docker, Docker Compose, Kubernetes (Helm chart + `k3d`), Prometheus, and Grafana
