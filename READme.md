# Order Notification System

An asynchronous e-commerce order processing system built on AWS, handling the full checkout-to-confirmation lifecycle.

## Architecture

```
User → API Gateway (JWT) → ALB → ECS Order API
                                      │
                                      ├── RDS (PostgreSQL) — orders, products, inventory
                                      ├── ElastiCache (Redis) — cache-aside for product pricing
                                      └── SQS OrderQueue
                                              │
                                      ECS OrderProcessor (worker)
                                        ├── Atomic stock deduct (UPDATE … WHERE stock >= qty)
                                        ├── CONFIRMED / FAILED status write
                                        └── SNS OrderEvents (fan-out)
                                                ├── Lambda PushSender → CloudWatch log
                                                └── SQS EmailQueue → ECS Email Worker → SES
```

## How it works

1. `POST /orders` validates input, prices the order from Redis cache, writes a `PENDING` row to Postgres, enqueues `{orderId}` to SQS, and returns **202 Accepted**.
2. The **OrderProcessor** worker consumes the message, atomically deducts stock per line item inside a single transaction, and sets the order to `CONFIRMED` or `FAILED`.
3. The worker publishes the outcome to **SNS**, which fans out to independent subscribers (push notification Lambda, email worker) — a failure in one leaves the others unaffected.

## Key design decisions

- **Async checkout (SQS)** — the API returns immediately after enqueueing; inventory deduction and notifications happen in the background.
- **Atomic SQL for stock** — `UPDATE products SET stock = stock - qty WHERE stock >= qty` prevents overselling without application-level locking.
- **Cache-aside excludes stock** — Redis caches product name and price (stable data), not stock (changes on every order). The database remains the single source of truth for inventory.
- **SNS fan-out over direct SQS publish** — subscribers scale and fail independently. Adding a new consumer requires no changes to the order processor.
- **Idempotent processing** — `SELECT … FOR UPDATE` + a `PENDING` status guard ensures at-least-once SQS delivery never double-deducts stock.
- **One image, multiple profiles** — the API and worker deploy from the same Docker image, differentiated by Spring profiles (`default` vs `worker`).

## Tech stack

| Layer | Service |
|---|---|
| API | Spring Boot 3.5 / Java 21, ECS Fargate, ALB |
| Auth | Cognito (JWT), API Gateway, IAM scoped task roles |
| Database | RDS PostgreSQL, Flyway migrations |
| Cache | ElastiCache Redis (cache-aside) |
| Messaging | SQS (order queue + DLQs), SNS (event fan-out) |
| Notifications | Lambda (push stub), SES (email) |
| CI/CD | CodeBuild → ECR, digest-pinned task definitions |
| Secrets | AWS Secrets Manager (DB credentials) |

## Running locally

```bash
# Seed the database
./scripts/seed-dev.ps1

# Start an SSM tunnel to ElastiCache
./scripts/redis-tunnel.ps1

# Run with both API and worker profiles
./mvnw spring-boot:run "-Dspring-boot.run.profiles=dev,worker"

# Place a test order
./scripts/place-order.ps1 happy
```
