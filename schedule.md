# 📅 5-Day Finish Plan — Order Notification System

**2026-08-17 → 2026-08-21** · full architecture and rationale live in [`intern-order-v2.md`](./intern-order-v2.md)

Five days does **not** fit Weeks 3–6 as written. This plan keeps the parts that carry the
architecture story and explicitly cuts the rest. Read the **Cut** list before starting.

---

## Where you're starting from

| Area | State on 2026-08-17 |
|---|---|
| Order API on ECS | ✅ deployed, healthy, `order-api:3` behind the internal ALB |
| `POST /orders` → SQS | ✅ enqueues `{orderId}`, returns 202 — the old `/ship` drift is fixed |
| OrderProcessor code | ✅ written, compiles — **never executed** |
| `Order-Queue` + DLQ | ✅ visibility 60s, redrive → `OrderDLQ`, `maxReceiveCount: 3` |
| OrderProcessor on ECS | ❌ no service, no task definition, no worker task role |
| Redis invalidation in worker | ❌ missing — step 3b of the Happy Path |
| SNS / Lambda / EmailQueue / SES | ❌ nothing exists (0 topics, 0 functions) |
| Public reachability | ❌ REST API v1 still live; VPC Link `fnrzka` AVAILABLE but wired to nothing |
| CloudWatch alarms / dashboard / X-Ray | ❌ not started |

---

## Day 1 — Make it reachable (Week 1 finish)

Independent of everything else, and it's the piece that has been blocked longest.

- [ ] Create an **HTTP API (v2)** — *not* another REST API.
- [ ] Add a **JWT authorizer**: issuer `https://cognito-idp.ap-northeast-1.amazonaws.com/ap-northeast-1_mISvPDuwS`
      (no trailing slash), audience = the app client id.
- [ ] Add a **private integration** through VPC Link `fnrzka` → the internal ALB listener.
- [ ] Routes: `POST /orders`, `GET /orders/{id}/status`. **Do not** route `/actuator/**`.
- [ ] `curl` from the laptop with a real token, then delete REST API `08pkx6nsce`.

> ⚠️ Send the **ID token**, not the access token. A Cognito access token has no `aud` claim,
> so the authorizer's audience check fails with a 401 that looks like a bad token.
>
> ⚠️ The VPC Link's security group must be allowed **inbound on the ALB's SG**, or every
> request times out at 30s with no log on the ECS side.

---

## Day 2 — Prove and deploy the worker (Week 3 finish)

The code exists and compiles; none of it has ever executed. **Highest-risk day.**

- [ ] **Close the cache gap first:** after `processOrder` commits, delete `inventory:{productId}`
      for every line. Do it *after* the transaction returns, not inside it.
- [ ] **Run it locally:** `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev,worker`
      (Redis tunnel up). Remember: laptop and ECS share one database — a local worker eats
      real messages off the real queue.
- [ ] **Drill 1 — happy path:** `PENDING` → `CONFIRMED`, stock down, message gone.
- [ ] **Drill 2 — out of stock:** order qty > stock → `FAILED`, message **deleted** (not retried).
- [ ] **Drill 3 — DLQ:** `aws sqs send-message` with an `orderId` that doesn't exist →
      `ResourceNotFoundException` propagates → 3 redeliveries → message appears in `OrderDLQ`.
- [ ] **Deploy:** new task role `ecs-orderprocessor-task`, new task definition `order-processor:1`
      (same image digest, `SPRING_PROFILES_ACTIVE=worker`), new service `order-processor-service`,
      `desiredCount` 1, **no load balancer, no target group**.

> ⚠️ The task role needs `ReceiveMessage`, `DeleteMessage`, `GetQueueAttributes` **and
> `ChangeMessageVisibility`** — the Spring Cloud AWS listener extends visibility while
> working, and without that last one it fails in a way that reads like an empty queue.
>
> ⚠️ No ALB means **no health check**. A crash-looping worker is completely silent.
> Watch the CloudWatch log group for the first few minutes after deploy.

---

## Day 3 — SNS + Lambda PushSender (Week 4, half)

- [ ] Create SNS topic `OrderEvents`.
- [ ] Publish from the **listener**, after `processOrder`/`markFailed` return — same
      after-the-commit rule the controller already follows for the enqueue.
      `ORDER_CONFIRMED` on success, `ORDER_FAILED` on insufficient stock.
      Put the event type in a **message attribute** so filter policies can work on Day 4.
- [ ] Write **Lambda PushSender** (Python, console editor is fine) subscribed to the topic.
      It logs the notification to CloudWatch — no FCM/APNs.
- [ ] Add `sns:Publish` to the worker task role. Rebuild → new task def revision → redeploy.

---

## Day 4 — EmailQueue + Email Worker + SES (Week 4 done)

- [ ] Create `EmailQueue` + `EmailDLQ`, subscribe `EmailQueue` to `OrderEvents`.
      Set the **raw message delivery** and access policy so SNS can write to it.
- [ ] Add an `@Profile("email")` listener to the **same image** — a third profile, not a third
      repo. Render a plain-text body and send via SES.
- [ ] Verify the sender **and** the recipient identity in SES — the account is in the sandbox,
      so unverified recipients are rejected.
- [ ] Deploy as `email-worker-service`.
- [ ] **Prove the fan-out is independent:** stop `email-worker-service`, place an order,
      confirm the Lambda still logs its notification. That is the whole point of SNS.

---

## Day 5 — Observability + failure drills (Week 6 core)

- [ ] **CloudWatch alarm:** `ApproximateNumberOfMessagesVisible > 0` on `OrderDLQ` → SNS → your email.
      This is the highest-value hour of the week; do it before the dashboard.
- [ ] Dashboard: queue depth for both queues, ECS CPU/memory for all three services,
      Lambda invocations and errors.
- [ ] Custom metric: orders confirmed vs. failed.
- [ ] **End-to-end demo run:** happy path, out-of-stock, worker crash (stop the service
      mid-flight and watch redelivery), DLQ alert firing.
- [ ] Write the DLQ replay runbook — even three lines is enough.

---

## Cut, deliberately

| Cut | Why |
|---|---|
| **X-Ray** | A full day of SDK instrumentation across 4 runtimes for a trace picture. Highest cost, lowest demo value. |
| **Idempotency key on POST /orders** | The worker's `PENDING` status guard already makes the *consumer* idempotent, which is the concept being tested. A duplicate-submit key is a nice-to-have. |
| **Visibility timeout tuning** | 60s is already correct for this workload. Be ready to *explain* the tradeoff instead. |
| **SNS filter policies** | Only if Day 4 finishes early. Both subscribers want every event today. |
| **Load test, EventBridge, S3 presigned URL** | Open items, post-Week 6. |

---

## If you fall behind

Drop in this order: Day 5 items 2–3 → Day 4 entirely (SES sandbox is the likeliest time
sink) → Day 3's Lambda. **Never** drop Day 2 — the worker is the spine of the architecture,
and without it Days 3–5 have nothing to hang off.

> 🧹 Cleanup owed: `ShipService` + `Order-Shipping-Queue` are left over from the old flow
> and nothing consumes them. Either delete both, or re-model `POST /orders/{id}/ship` as a
> plain `CONFIRMED → SHIPPED` status transition. Don't leave a dead queue in the demo.
