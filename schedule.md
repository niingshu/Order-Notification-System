# 📅 Week 3 + 4 Finish Plan — Order Notification System

**Scope: finish Weeks 3 and 4 completely.** Weeks 5–6 and the Week 1 HTTP API are deferred —
see [Deferred](#deferred) at the bottom for what that costs and why it's the right trade.
Full architecture and rationale live in [`intern-order-v2.md`](./intern-order-v2.md).

Four working blocks, roughly one per day (2026-08-18 → 2026-08-21), but the **gates** matter
more than the dates. Don't start a block until the previous gate is green.

---

## Where you're starting from

| Area | State on 2026-08-18 |
|---|---|
| Order API on ECS | ⚠️ deployed and healthy, but `order-api:3` runs the image built from `8761093` (2026-08-10). **It predates every SQS commit** — no enqueue, no `spring-cloud-aws-starter-sqs`. |
| `POST /orders` → SQS | ✅ in code — enqueues `{orderId}`, returns 202, `/ship` drift fixed. ❌ never run, and not in the deployed image. |
| OrderProcessor code | ✅ written, compiles — **never executed** |
| `Order-Queue` + DLQ | ✅ visibility 60s, redrive → `OrderDLQ`, `maxReceiveCount: 3` |
| OrderProcessor on ECS | ❌ no service, no task definition, no worker task role |
| Redis invalidation in worker | ❌ missing — step 3b of the Happy Path |
| SNS / Lambda / EmailQueue / SES | ❌ nothing exists (0 topics, 0 functions) |

Seed data: user `1111…`, Mouse `2222…` (stock 10), Keyboard `3333…` (stock 4).
`order.json` in the repo root is a ready request body. `order.json` takes 1 Keyboard per run,
so you get **four** happy-path runs before it dries up — `UPDATE products SET stock = 10;` to reset.

---

## Block 1 — Prove the worker locally  ·  *Week 3*

The code exists and compiles; none of it has ever executed. **Highest-risk block in the plan.**

Run the API and the worker as **one process** for the first pass — it avoids the port-8080
collision and there is nothing to learn from two terminals yet.

```powershell
.\scripts\redis-tunnel.ps1                                    # terminal 1
.\mvnw spring-boot:run "-Dspring-boot.run.profiles=dev,worker" # terminal 2
curl -X POST http://localhost:8080/orders -H "Content-Type: application/json" -d "@order.json"
```

- [ ] **Smoke test.** Watch for `Received order <uuid> from OrderQueue`. That one line proves
      profile activation, long-polling, IAM `ReceiveMessage`, Jackson deserialization and bean
      wiring all at once. Then `GET /orders/{id}/status` → `CONFIRMED`, stock 10→8 and 4→3.
- [ ] **Drill — idempotency.** Re-send the same `orderId` to the queue by hand after it is
      `CONFIRMED`. The `PENDING` guard should skip it and stock must **not** move again.
- [ ] **Drill — out of stock.** Order qty > stock → `FAILED`, message **deleted**, not retried.
- [ ] **Drill — partial rollback.** Two items, where the *second* exceeds stock. Neither line
      may be deducted. This is the only drill that proves the transaction boundary is real —
      everything else passes even with a broken per-deduct transaction. **Do not skip it.**
- [ ] **Drill — DLQ.** `aws sqs send-message` with an `orderId` that doesn't exist →
      `ResourceNotFoundException` propagates → 3 receives → the message lands in `OrderDLQ`.
- [ ] **Now** add the Redis invalidation: after `processOrder` commits, delete
      `inventory:{productId}` for every line — *after* the transaction returns, not inside it.
      Re-run the happy path.

> ⚠️ Add the cache invalidation **last**, not first. Stacking new code on never-run code means
> a failure tells you nothing about which half broke.
>
> ⚠️ Laptop and ECS share one database *and* one queue. A local worker eats real messages.
>
> ⚠️ If the smoke test produces **silence**, that is indistinguishable from an empty queue —
> start digging after ~30s rather than waiting.

**Gate:** all five drills pass locally.

---

## Block 2 — Deploy the worker to ECS  ·  *Week 3 done*

- [ ] New task role `ecs-orderprocessor-task`: `ReceiveMessage`, `DeleteMessage`,
      `GetQueueAttributes`, `ChangeMessageVisibility` on `Order-Queue`, plus
      `secretsmanager:GetSecretValue` on the RDS secret.
- [ ] Push, let CodeBuild produce the image, note the new digest.
- [ ] **Redeploy the API too — `order-api:4`.** The running `order-api:3` is built from
      `8761093` (2026-08-10) and predates every SQS commit, so it does not enqueue at all.
      Point the new revision at the digest you just built. Without this the worker has
      nothing to consume and the gate below can never go green.
- [ ] Task definition `order-processor:1` — **the same digest** as `order-api:4`,
      `SPRING_PROFILES_ACTIVE=worker`.
- [ ] Service `order-processor-service`, `desiredCount` 1, **no load balancer, no target group**.
- [ ] Verify in the cloud: stop your local worker, place an order through the deployed API,
      watch the ECS log group confirm it.

> ⚠️ `ChangeMessageVisibility` is the one people omit — the Spring Cloud AWS listener extends
> visibility while working, and without it the failure reads like an empty queue.
>
> ⚠️ No ALB means **no health check**. A crash-looping worker is completely silent. Watch the
> log group for the first few minutes after the deploy.
>
> ⚠️ Keep the ECS worker at `desiredCount=0` whenever you are running a worker on the laptop,
> or the two compete for the same messages.

**Gate:** an order placed against the deployed API reaches `CONFIRMED` with no laptop involved.
**Week 3 is now complete.**

---

## Block 3 — SNS + Lambda PushSender  ·  *Week 4, half*

- [ ] Create SNS topic `OrderEvents`.
- [ ] Publish from the **listener**, after `processOrder` / `markFailed` return — the same
      after-the-commit rule the controller already follows for the enqueue. Publishing inside
      `processOrder` means a rollback can emit `ORDER_CONFIRMED` for an order that never was.
- [ ] `ORDER_CONFIRMED` on success, `ORDER_FAILED` on insufficient stock. Put the event type in
      a **message attribute**, not just the body — filter policies can only read attributes.
- [ ] **Lambda PushSender** (Python, console editor is fine) subscribed to the topic. It logs
      the notification to CloudWatch — no FCM/APNs, no mobile app.
- [ ] Add `sns:Publish` to the worker task role. Rebuild → new task def revision → redeploy.

**Gate:** placing an order produces a CloudWatch log line from the Lambda.

---

## Block 4 — EmailQueue + Email Worker + SES  ·  *Week 4 done*

- [ ] Create `EmailQueue` + `EmailDLQ`, subscribe `EmailQueue` to `OrderEvents`. Set **raw
      message delivery** and an access policy that lets SNS write to the queue.
- [ ] Add an `@Profile("email")` listener to the **same image** — a third profile, not a third
      repo. Render a plain-text body, send via SES.
- [ ] Verify sender **and** recipient identities in SES — the account is in the sandbox, so
      unverified recipients are rejected outright.
- [ ] Deploy as `email-worker-service`, `desiredCount` 1, no load balancer.
- [ ] **Prove the fan-out is independent:** stop `email-worker-service`, place an order,
      confirm the Lambda still logs. That is the entire argument for SNS over publishing to
      two queues directly — and it is the thing to demo.
- [ ] *Stretch:* SNS filter policies, now that the event type is a message attribute.

**Gate:** one order produces both an email and a Lambda log line, and killing either subscriber
leaves the other working. **Week 4 is now complete.**

---

## Deferred

Not cut — postponed, with a reason for each. Be ready to say these out loud.

| Deferred | Why it can wait |
|---|---|
| **Week 1 — HTTP API + JWT** | Blocks nothing downstream. The API already works; this only changes *who can reach it*. Test from the bastion until then. |
| **Week 5 — idempotency key on `POST /orders`** | The worker's `PENDING` guard already makes the *consumer* idempotent, which is the concept being examined. A duplicate-submit key is additive. |
| **Week 5 — visibility timeout tuning** | 60s is already correct for this workload. Explain the tradeoff instead of changing it. |
| **Week 6 — CloudWatch alarm on `OrderDLQ`** | Cheapest high-value item in the whole project — roughly one hour. Do this first when Weeks 5–6 resume. |
| **Week 6 — dashboard, custom metrics** | Presentation, not behaviour. |
| **Week 6 — X-Ray** | A day of SDK instrumentation across four runtimes for a trace picture. Highest cost, lowest demo value. |

---

## If you fall behind

Drop Block 4 first — SES sandbox verification is the likeliest time sink, and Block 3 alone
already demonstrates fan-out with one subscriber. **Never** drop Blocks 1–2: the worker is the
spine, and Blocks 3–4 have nothing to hang off without it.

> 🧹 Cleanup owed: `ShipService` + `Order-Shipping-Queue` are left over from the old flow and
> nothing consumes them. Either delete both, or re-model `POST /orders/{id}/ship` as a plain
> `CONFIRMED → SHIPPED` status transition. Don't leave a dead queue in the demo.
