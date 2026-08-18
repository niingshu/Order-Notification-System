# AWS Intern Project — Order Notification System (v2)
### Phiên bản cắt gọn — 6 tuần | Độ khó: ★★★★☆

---

## So sánh với v1

| | v1 (đầy đủ) | v2 (cắt gọn) |
|---|---|---|
| ECS services | 4 | **2** |
| Lambda | 0 | **1** |
| SQS queues | 3 + DLQ | **2 + DLQ** |
| Tổng service | ~23 | **~15** |
| Timeline | 8–10 tuần | **6 tuần** |
| Bỏ ra | Push Worker ECS, S3 presigned URL, CloudFront, WAF | |

**Thay đổi chính:** ECS Push Worker → **Lambda PushSender**
→ Vừa đơn giản hơn, vừa dạy thêm trade-off Lambda vs ECS

---

## Kiến trúc tổng quan

```
                          ┌──────────────┐
                          │   Cognito    │
                          │ (User Pool)  │
                          └──────▲───────┘
                                 │ validate JWT
User ─────────────▶ API Gateway  │
                          │      │
                   ┌──────▼──────────────┐
                   │  ALB                │
                   └──────┬──────────────┘
                          │
             ┌────────────▼────────────────┐
             │   ECS — Order API Service   │◀── ECR
             │  POST /orders               │
             │  POST /orders/{id}/ship     │  {}
             │  GET  /orders/{id}/status   │
             └───┬──────────┬──────────────┘
                 │          │
         ┌───────▼──┐  ┌────▼───────────┐
         │   RDS    │  │  ElastiCache   │
         │(orders,  │  │  (Redis)       │
         │inventory)│  │  inventory     │
         └──────────┘  │  cache         │
                       └────────────────┘
                 │
          ┌──────▼──────────────┐
          │  SQS — OrderQueue   │  + DLQ SQS
          └──────┬──────────────┘
                 │
    ┌────────────▼──────────────┐
    │  ECS — OrderProcessor     │◀── ECR
    │  1. atomic inventory      │
    │  2. update status         │
    │  3. publish SNS           │
    └────────────┬──────────────┘
                 │
          ┌──────▼──────┐
          │  SNS Topic  │  (fan-out)
          └──────┬──────┘
                 │
     ┌───────────┴───────────────┐
     │       (fan-out)           │
┌────▼──────────────┐   ┌────────▼───────────┐
│  SQS — EmailQueue │   │  Lambda            │
│  + DLQ            │   │  PushSender        │
└────┬──────────────┘   └────────┬───────────┘
     │                           │
┌────▼──────────────┐      (log to CloudWatch
│  ECS — Email      │       hoặc mock push)
│  Worker           │
└────┬──────────────┘
     │
┌────▼────┐
│   SES   │
└─────────┘

── X-Ray trace toàn bộ luồng ──
── CloudWatch Alarms + Dashboard ──
── Secrets Manager (DB pass, API keys) ──
```

---

## Mapping service → vai trò

| Service | Vai trò |
|---|---|
| **Cognito** | User Pool, phát JWT, xác thực tại API Gateway |
| **API Gateway** | Public entry, validate JWT, route vào ALB |
| **ALB** | Load balance vào ECS Order API |
| **ECS — Order API** | Tạo order, enqueue SQS, trả status |
| **ECS — OrderProcessor** | Consume SQS: atomic inventory deduct, update status, publish SNS |
| **RDS (PostgreSQL)** | Lưu orders, products, inventory |
| **ElastiCache (Redis)** | Cache inventory, rate limit per user |
| **SQS — OrderQueue** | Buffer order mới, at-least-once delivery |
| **SNS Topic** | Fan-out OrderEvent → EmailQueue + Lambda |
| **SQS — EmailQueue** | Buffer email job — subscriber 1 của SNS |
| **ECS — Email Worker** | Consume EmailQueue → render template → SES |
| **SES** | Gửi transactional email |
| **Lambda — PushSender** | Subscriber 2 của SNS — gửi push hoặc log notification |
| **SQS — DLQ** | Nhận message thất bại (OrderDLQ + EmailDLQ) |
| **CloudWatch** | Metrics, alarms, dashboard |
| **X-Ray** | Distributed tracing |
| **Secrets Manager** | DB password, SES credentials |
| **ECR** | Docker image cho 2 ECS service |

---

## Tại sao Lambda cho PushSender, không phải ECS?

```
ECS Push Worker:
  - Cần Dockerfile, Task Definition, Service, ALB/Service Connect
  - Chạy 24/7 dù không có message → tốn tiền
  - Setup FCM/APNs thật: phức tạp, cần mobile app để test

Lambda PushSender:
  - Không cần container, không cần server
  - Chỉ chạy khi SNS trigger → pay per invocation
  - Cold start không vấn đề (notification không cần P99 < 100ms)
  - Intern học được: "khi nào dùng Lambda, khi nào dùng ECS"
```

**Rule of thumb intern cần nhớ:**
- Chạy liên tục, long-running, stateful → **ECS**
- Trigger-based, short burst, stateless → **Lambda**

---

## Luồng đặt hàng (Happy Path)

```
1. User  ──▶  POST /orders
             [API Gateway kiểm tra JWT từ Cognito]
             ──▶  ALB ──▶  ECS Order API

2. Order API:
   a. Check inventory trong ElastiCache (cache-aside)
      └─ nếu rõ ràng hết hàng → reject 400 ngay
   b. INSERT order vào RDS (status = PENDING)
   c. Enqueue { orderId } vào SQS OrderQueue
   d. Trả 202 Accepted

3. ECS OrderProcessor (consume SQS):
   a. Atomic inventory deduct:
      UPDATE products SET stock = stock - qty
      WHERE id = ? AND stock >= qty
      → 0 rows affected = hết hàng
   b. Nếu thành công:
      ├─ UPDATE orders SET status = CONFIRMED
      ├─ Invalidate ElastiCache key
      ├─ SNS publish ORDER_CONFIRMED
      │    ├─ SQS EmailQueue → Email Worker → SES
      │    └─ Lambda PushSender → log / mock push
      └─ SQS delete_message
   c. Nếu hết hàng (InsufficientStockError):
      ├─ UPDATE orders SET status = FAILED
      ├─ SNS publish ORDER_FAILED
      └─ SQS delete_message
   d. Nếu infra error (DB timeout...):
      └─ KHÔNG delete → SQS tự retry sau visibility timeout
```

## Luồng thất bại

```
OrderProcessor crash giữa chừng:
  → SQS visibility timeout hết → message re-appear → retry
  → Sau maxReceiveCount lần → chuyển vào OrderDLQ
  → CloudWatch Alarm DLQ > 0 → intern nhận alert

Email Worker crash sau N lần retry:
  → SQS chuyển vào EmailDLQ
  → Lambda PushSender vẫn chạy bình thường (fan-out độc lập)
```

---

## Database Schema

```sql
CREATE TABLE users (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email       TEXT UNIQUE NOT NULL,
    cognito_sub TEXT UNIQUE NOT NULL,
    created_at  TIMESTAMP DEFAULT NOW()
);

CREATE TABLE products (
    id    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name  TEXT NOT NULL,
    price NUMERIC(10,2) NOT NULL,
    stock INT NOT NULL DEFAULT 0
);

CREATE TABLE orders (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id      UUID REFERENCES users(id),
    status       VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    -- PENDING | CONFIRMED | SHIPPED | DELIVERED | FAILED
    total_amount NUMERIC(10,2) NOT NULL,
    created_at   TIMESTAMP DEFAULT NOW(),
    updated_at   TIMESTAMP DEFAULT NOW()
);

CREATE TABLE order_items (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id   UUID REFERENCES orders(id),
    product_id UUID REFERENCES products(id),
    quantity   INT NOT NULL,
    unit_price NUMERIC(10,2) NOT NULL
);
```

---

## OrderProcessor Worker — pseudocode

```python
def process_order(message):
    order_id = message["orderId"]
    items = db.query("SELECT * FROM order_items WHERE order_id = ?", order_id)

    try:
        with db.transaction():
            for item in items:
                rows = db.execute("""
                    UPDATE products SET stock = stock - ?
                    WHERE id = ? AND stock >= ?
                """, item.quantity, item.product_id, item.quantity)
                if rows == 0:
                    raise InsufficientStockError(item.product_id)

            db.execute("UPDATE orders SET status='CONFIRMED' WHERE id=?", order_id)

        for item in items:
            redis.delete(f"inventory:{item.product_id}")

        sns.publish(topic="OrderEvents", event="ORDER_CONFIRMED", order_id=order_id)
        sqs.delete_message(message)

    except InsufficientStockError:
        db.execute("UPDATE orders SET status='FAILED' WHERE id=?", order_id)
        sns.publish(topic="OrderEvents", event="ORDER_FAILED", order_id=order_id)
        sqs.delete_message(message)

    # infra error → không delete → SQS retry
```

---

## 6-Week Roadmap

> **📍 CURRENT STATUS — updated 2026-08-17**
>
> Legend: `[x]` done · `[~]` partial · `[ ]` not started
>
> **The Order API is deployed and healthy on ECS Fargate.** `order-api-service` in cluster `order-notification-system` runs task definition `order-api:3` behind the internal ALB `order-system-alb`, and its target passes the `/actuator/health/readiness` check — which means Spring is up *and* the RDS connection is live. `desiredCount` is 1.
>
> **The build pipeline works end to end:** CodeCommit → CodeBuild (`buildspec.yml`) → ECR `order-notification-system-route`, tagged with both the commit SHA and `latest`. The task definition pins the image by **digest**, so every rebuild needs a new task definition revision.
>
> **✅ The design drift is fixed.** `POST /orders` now enqueues `{orderId}` to `Order-Queue` after the commit and returns **202 Accepted** with a `Location` header pointing at `/orders/{id}/status`. This matches the Happy Path above. `ShipService` → `Order-Shipping-Queue` is now a **vestige** of the old flow: nothing consumes it, and it should be deleted once `/ship` is re-modelled as a status transition.
>
> **✅ The OrderProcessor is written and compiles — but has never been run.** `OrderQueueListener` (`@Profile("worker")`) → `OrderProcessorService`, with the real concurrency work done:
> - `findByIdForUpdate` — `SELECT … FOR UPDATE`, so two workers racing the same order serialise
> - a `PENDING` status guard — the idempotency check that makes at-least-once redelivery safe
> - `deductStock` — `UPDATE … WHERE stock >= :qty`, atomic check-and-deduct, `0 rows` = out of stock
> - `markFailed` in its **own** transaction, because `processOrder`'s has already rolled back
> - `InsufficientStockException` is caught in the listener (settled outcome → delete the message); everything else propagates (delivery failure → redeliver → DLQ)
>
> **✅ SQS resilience config is live.** `Order-Queue` has `VisibilityTimeout: 60` and a redrive policy to **`OrderDLQ` at `maxReceiveCount: 3`**. There is no alarm on it yet, so a poisoned message lands there silently.
>
> **⚠️ Nothing outside the VPC can reach the API yet.** The ALB is `internal` and API Gateway is still a **REST API (v1)** (`08pkx6nsce`), whose VPC Link can only front an NLB — it cannot target an ALB. The v2 VPC Link `fnrzka` exists and is AVAILABLE but is wired to nothing; the missing piece is an **HTTP API with a Cognito JWT authorizer** pointed at it. Until then, test with `curl` from the bastion.
>
> **⚠️ Known deviations** (deliberate, see the memo below the roadmap): the `priv_*` subnets all share one route table with an IGW route, so they are not truly private — tasks run with `assignPublicIp=ENABLED` and egress `443 → 0.0.0.0/0`. RDS is still `PubliclyAccessible`. Laptop dev and the deployed app share one database.
>
> **Not deployed:** there is no `order-processor` ECS service and no worker task definition — only `order-api:2` and `order-api:3` exist, and the only task role is `ecs-orderapi-sqs-task` (which grants `SendMessage`, not `ReceiveMessage`).
>
> **Not started at all:** SNS topic (0 topics exist), Lambda PushSender (0 functions exist), EmailQueue, Email Worker, SES, idempotency key, cache invalidation from the worker, CloudWatch alarms/dashboard, X-Ray.
>
> **You are here:** Week 2 complete, Week 3 code-complete but unproven and undeployed. → See [`schedule.md`](./schedule.md) for the 5-Day Finish Plan.

```
Week 1 — Auth & Entry Point                              [~] JWT path not wired to the ALB yet
  ├─ [x] IAM: role, policy, least privilege                (+ ecs-task-execution, ecs-orderapi-sqs-task)
  ├─ [x] Cognito: User Pool, App Client, JWT
  ├─ [~] API Gateway: JWT Authorizer, route → ALB          (REST API v1 CANNOT reach an internal ALB —
  │                                                         needs an HTTP API v2 + VPC Link fnrzka)
  └─ [Shopify] OAuth 2.0 flow is like this JWT flow

Week 2 — Core Data & Compute                             [x] complete — API deployed and healthy
  ├─ [x] RDS: PostgreSQL, private subnet, security group   (JPA + Flyway V1, task reaches it via sgp-app1)
  ├─ [x] ElastiCache: Redis                                (cache-aside in InventoryCacheService)
  ├─ [x] Secrets Manager                                   (spring.config.import at bootstrap, task role)
  ├─ [x] ECS Order API: Fargate, Task Definition, ALB      (order-api:3 · internal ALB · target healthy)
  ├─ [x] Docker + CodeBuild + ECR                          (multi-stage build, digest-pinned image)
  └─ [Shopify] MySQL + Redis are the backbone of Shopify

Week 3 — Async Processing                                [~] code complete, never run, not deployed
  ├─ [x] SQS: send message into OrderQueue (producer)      OrderQueueProducer, called from POST /orders
  ├─ [x] SQS: visibility timeout, at-least-once, DLQ config  60s · OrderDLQ · maxReceiveCount 3
  ├─ [~] ECS OrderProcessor Worker: consume SQS            code written (@Profile worker); NO ECS service yet
  ├─ [x] Atomic SQL inventory deduct                       ProductsRepository.deductStock
  ├─ [ ] Failure scenarios: out-of-stock, crash, DLQ       never exercised
  ├─ [ ] Invalidate the Redis key after a successful deduct  MISSING — step 3b of the Happy Path
  └─ [Shopify] Sidekiq worker = ECS Worker + SQS

Week 4 — Event Fan-out                                   [ ] not started
  ├─ [ ] SNS: topic, subscription, filter policy
  ├─ [ ] SQS EmailQueue + ECS Email Worker + SES
  ├─ [ ] Lambda PushSender: SNS trigger, compare vs ECS Worker
  ├─ [ ] Fan-out: Email failure doesn't affect Push
  └─ [Shopify] Webhook system = SNS fan-out

Week 5 — Resilience                                      [~] DLQ config done, nothing else
  ├─ [~] DLQ: config, alarm, replay runbook                config live; alarm + runbook missing
  ├─ [~] Idempotency: Order API + OrderProcessor           processor done (PENDING guard); API key missing
  ├─ [ ] ElastiCache TTL, cache invalidation
  ├─ [ ] Visibility timeout tuning
  └─ [Shopify] Webhook retry 48h = DLQ + backoff

Week 6 — Observability & End-to-end                      [ ] not started
  ├─ [ ] X-Ray: trace through API Gateway → ECS → SQS → SNS → Lambda
  ├─ [ ] CloudWatch: custom metric, alarm, dashboard
  ├─ [ ] Test: happy path, out-of-stock, worker crash, DLQ alert
  └─ [Shopify] OpenTelemetry + Datadog = X-Ray leveled up
```

---

## 📌 What to do next

**→ [`schedule.md`](./schedule.md) — the Week 3 + 4 Finish Plan.**

Four blocks with gates between them, the traps in each, and what was deferred. Current scope
is **finishing Weeks 3 and 4 completely**; the Week 1 HTTP API and Weeks 5–6 come after.
That file is the working schedule; this one stays the architecture reference.

> 🔧 **Deferred infrastructure work** (deliberate choices, not oversights):
> - **The `priv_*` subnets aren't private.** All seven subnets share one route table with a `0.0.0.0/0 → IGW` route, so the tiering is enforced by security groups alone. Tasks therefore need `assignPublicIp=ENABLED` and `sgp-app1` has egress `443 → 0.0.0.0/0` for ECR, S3, CloudWatch Logs, Secrets Manager, and SQS. The tight fix is interface VPC endpoints (≈$100/mo) or a NAT Gateway (≈$40/mo); scoping to ECR's IPs is not possible — there is no managed prefix list for it and the addresses rotate.
> - **RDS is `PubliclyAccessible: true`**, reachable from a laptop IP allowlist. Can be turned off now that ECS reaches it privately.
> - **One database for dev and deployed.** This is why a dev-only Flyway location broke the container; seed data now lives in `scripts/seed-dev.sql` and is run by hand. A second database on the same instance would remove the hazard for free.
> - **`desiredCount` is 1.** Raise to 2 for genuine multi-AZ redundancy and to exercise rolling deploys.

---

## Open Items (nâng cao nếu còn thời gian)

| # | Item | Tuần thêm vào |
|---|------|---------------|
| 1 | Idempotency key trên Order API | Week 5 |
| 2 | SNS filter policy cho EmailQueue / Lambda | Week 4 |
| 3 | S3 presigned URL cho order attachment | Sau Week 6 |
| 4 | EventBridge: unshipped order alert | Sau Week 6 |
| 5 | Load test: 100 orders/s, quan sát SQS lag | Sau Week 6 |

---

## Concepts cốt lõi intern phải giải thích được

- **202 vs 201**: tại sao Order API trả 202 Accepted thay vì xử lý sync?
- **Visibility timeout**: đặt quá ngắn thì sao? Quá dài thì sao?
- **At-least-once delivery**: tại sao OrderProcessor phải idempotent?
- **SNS fan-out**: tại sao không publish trực tiếp vào 2 SQS?
- **Lambda vs ECS**: khi nào dùng cái nào? PushSender dùng Lambda vì sao?
- **Cache-aside**: khi nào invalidate? Race condition nếu invalidate sai lúc?
- **DLQ**: message vào DLQ khi nào? Replay bằng cách nào?
