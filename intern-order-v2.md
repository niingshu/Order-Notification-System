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

> **📍 CURRENT STATUS — updated 2026-08-10**
>
> Legend: `[x]` done · `[~]` partial · `[ ]` not started
>
> **The Order API is deployed and healthy on ECS Fargate.** `order-api-service` in cluster `order-notification-system` runs task definition `order-api:3` behind the internal ALB `order-system-alb`, and its target passes the `/actuator/health/readiness` check — which means Spring is up *and* the RDS connection is live. `desiredCount` is 1.
>
> **The build pipeline works end to end:** CodeCommit → CodeBuild (`buildspec.yml`) → ECR `order-notification-system-route`, tagged with both the commit SHA and `latest`. The task definition pins the image by **digest**, so every rebuild needs a new task definition revision.
>
> **App code:** Spring Boot (Java 21) with JPA, Flyway (`V1__Order_System.sql`), Redis cache-aside (`InventoryCacheService`), DTOs, and a global exception handler. It reads the RDS password from **Secrets Manager at bootstrap via the task role** — no keys in the image, no `~/.aws` in the container. `ShipService` still only *produces* to SQS.
>
> **⚠️ Nothing outside the VPC can reach the API yet.** The ALB is `internal` and API Gateway is still a **REST API (v1)**, whose VPC Link can only front an NLB — it cannot target an ALB. The v2 VPC Link `fnrzka` already exists and is AVAILABLE; the missing piece is an **HTTP API with a Cognito JWT authorizer** pointed at it. Until then, test with `curl` from the bastion.
>
> **⚠️ Known deviations** (deliberate, see the memo below the roadmap): the `priv_*` subnets all share one route table with an IGW route, so they are not truly private — tasks run with `assignPublicIp=ENABLED` and egress `443 → 0.0.0.0/0`. RDS is still `PubliclyAccessible`. Laptop dev and the deployed app share one database.
>
> **Not started:** OrderProcessor consumer, SNS, Email Worker, Lambda PushSender, DLQ, observability.
>
> **You are here:** Week 2 complete. → Next: the HTTP API to make the deployment reachable, then the OrderProcessor consumer to finish Week 3.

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

Week 3 — Async Processing                                [~] in progress (producer done)
  ├─ [x] SQS: send message into OrderQueue (producer)      ✅ ShipService + SqsConfig
  ├─ [ ] SQS: visibility timeout, at-least-once, DLQ config
  ├─ [ ] ECS OrderProcessor Worker: consume SQS
  ├─ [ ] Atomic SQL inventory deduct
  ├─ [ ] Failure scenarios: out-of-stock, crash, DLQ
  └─ [Shopify] Sidekiq worker = ECS Worker + SQS

Week 4 — Event Fan-out                                   [ ] not started
  ├─ [ ] SNS: topic, subscription, filter policy
  ├─ [ ] SQS EmailQueue + ECS Email Worker + SES
  ├─ [ ] Lambda PushSender: SNS trigger, compare vs ECS Worker
  ├─ [ ] Fan-out: Email failure doesn't affect Push
  └─ [Shopify] Webhook system = SNS fan-out

Week 5 — Resilience                                      [ ] not started
  ├─ [ ] DLQ: config, alarm, replay runbook
  ├─ [ ] Idempotency: Order API + OrderProcessor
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

## 📌 What to do next (suggested order)

The Order API is deployed and healthy on ECS, but only reachable from inside the VPC. Suggested order:

**1. HTTP API + JWT authorizer (Week 1 finish).**
Create an **HTTP API (v2)** — not another REST API — with a JWT authorizer (issuer `https://cognito-idp.ap-northeast-1.amazonaws.com/ap-northeast-1_mISvPDuwS`, audience the app client id) and a private integration through VPC Link `fnrzka` to the internal ALB. This is what finally makes the deployment reachable. Delete the old REST API afterwards. Don't route `/actuator/**` through it.

**2. OrderProcessor consumer (Week 3 finish).**
The missing half of Week 3: consume OrderQueue → atomic inventory deduct → update order status → publish SNS. Ship it as the **same image with a `worker` Spring profile**, not a separate repo — it needs the existing entities and repositories. No ALB, no target group; give it its own task role with `ReceiveMessage`/`DeleteMessage` instead of `SendMessage`.

**3. Realign the enqueue point (do it with step 2).**
See the drift note below — decide the message contract before writing the consumer, not after.

**Then:** SNS fan-out (Week 4) → EmailQueue + Email Worker + Lambda PushSender → DLQ / idempotency (Week 5) → X-Ray / CloudWatch (Week 6).

> ⚠️ Design drift to fix later: right now you enqueue at `POST /orders/{id}/ship` with status `SHIPPED`. The doc's design enqueues `{orderId}` at `POST /orders`, and the **OrderProcessor** is what deducts inventory and sets `CONFIRMED`. Re-align the flow to the Happy Path above when you build OrderProcessor.   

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
