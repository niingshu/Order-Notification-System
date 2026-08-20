# 📅 Week 3 + 4 Finish Plan — Order Notification System

**Scope: finish Weeks 3 and 4 completely.** Weeks 5–6 and the Week 1 HTTP API are deferred —
see [Deferred](#deferred) at the bottom for what that costs and why it's the right trade.
Full architecture and rationale live in [`intern-order-v2.md`](./intern-order-v2.md).

Four working blocks, roughly one per day (2026-08-18 → 2026-08-21), but the **gates** matter
more than the dates. Don't start a block until the previous gate is green.

---

## Where you're starting from

| Area | State on 2026-08-20 |
|---|---|
| Order API on ECS | ✅ `order-api:4`, running the current image (`d443cf3`) — it enqueues |
| `POST /orders` → SQS | ✅ enqueues `{orderId}`, returns 202 — proven locally in Block 1 |
| OrderProcessor | ✅ all five drills passed locally 2026-08-18 |
| `Order-Queue` + DLQ | ✅ visibility 60s, redrive → `OrderDLQ`, `maxReceiveCount: 3` |
| OrderProcessor on ECS | ✅ `order-processor-service` running, worker profile confirmed in logs |
| End-to-end in the cloud | ⏳ **not yet run** — the one open item in Block 2 |
| SNS `OrderEvents` + `PushSender` | ✅ topic, subscription, invoke permission, handler — code written, drills not run |
| EmailQueue / SES | ❌ nothing exists — Block 4 |

Seed data (`.\scripts\seed-dev.ps1`, upserts so re-running resets stock): user `1111…`,
Mouse `2222…` 100, Keyboard `3333…` 50, Monitor `4444…` 1, Webcam `5555…` 0. Request bodies
in the repo root: `order.json`, `order-out-of-stock.json`, `order-rollback.json`.

---

## Block 1 — Prove the worker locally  ·  *Week 3*

Run the API and the worker as **one process** — it avoids the port-8080 collision and there
is nothing to learn from two terminals yet.

```powershell
.\scripts\seed-dev.ps1                                          # A: seed + leaves PG* set
.\scripts\redis-tunnel.ps1                                      # B: SSM tunnel, leave running
.\mvnw spring-boot:run "-Dspring-boot.run.profiles=dev,worker"  # C: watch this log
.\scripts\place-order.ps1 [happy|out-of-stock|rollback]         # D: one drill per run
```

Startup in C must show `The following 2 profiles are active: "dev", "worker"` and
`sqsListenerEndpointContainer#0 started`. Without the second line the listener does not
exist and the queue will look empty forever.

- [x] **Smoke test.** `Received order <uuid> from OrderQueue` — one line proving profile
      activation, long-polling, IAM `ReceiveMessage`, Jackson deserialization and bean wiring.
- [x] **Drill — idempotency.** Re-send the same `orderId` after `CONFIRMED`; the `PENDING`
      guard skips it and stock does not move again.
- [x] **Drill — out of stock.** Webcam (stock 0) → `FAILED`, message deleted, DLQ untouched.
- [x] **Drill — partial rollback.** Mouse + Webcam → `FAILED` with Mouse **unchanged**. The
      only drill that proves the transaction boundary; the rest pass even with per-deduct
      transactions.
- [x] **Drill — DLQ.** Hand-sent message for a nonexistent `orderId` → 3 receives → `OrderDLQ`.
- [x] **Cache eviction — deliberately not done.** `ProductCacheDto` caches id, name and price;
      the deduct changes only `stock`. Nothing cached goes stale, so an eviction here would be
      a no-op. Overselling is prevented by the atomic `UPDATE … WHERE stock >= :qty`, never by
      the cache. The doc's Happy Path step 3b assumes an *inventory* cache; this is a *pricing*
      cache, and that deviation is intentional.

> 💬 Asked "cache-aside — when do you invalidate?", the answer is: we cache price and name,
> which the deduct does not touch, so there is nothing to invalidate. If we cached stock,
> every deduct would need an eviction — and it still would not be authoritative, because the
> atomic SQL is what actually prevents overselling.
>
> 🔭 Week 5 option, not now: add `stock` to `ProductCacheDto`, reject obviously-out-of-stock
> orders with a 400 in `OrderService` before writing anything, and evict in the worker. That
> makes ElastiCache load-bearing instead of a pricing lookup. ~1–2 hours.
>
> ⚠️ Laptop and ECS share one database *and* one queue. A local worker eats real messages.

**Gate:** all five drills pass locally. ✅ **reached 2026-08-18. Block 1 complete.**

---

## Block 2 — Deploy the worker to ECS  ·  *Week 3 done*

Everything is built and deployed. **The end-to-end run has not happened yet** — that is the
only thing standing between here and Week 3 being done.

- [x] Task role `ecs-orderprocessor-task` + policy `ecs-orderprocessor-sqs`: `ReceiveMessage`,
      `DeleteMessage`, `GetQueueAttributes`, `ChangeMessageVisibility` on `Order-Queue`, plus
      `secretsmanager:GetSecretValue` on the RDS secret. No `SendMessage` — it only consumes.
- [x] Pushed `d443cf3`; CodeBuild run by hand →
      `sha256:281dabd403c1166401b135f61c298ae8b955b3719cf3876103a6dc43716e900e`.
- [x] Log group `/ecs/order-processor` created **before** the service.
- [x] `order-api:4` — same task definition as `:3`, repointed at the new digest. The old `:3`
      ran the 2026-08-10 image and could not enqueue at all.
- [x] `order-processor:1` — same digest, `SPRING_PROFILES_ACTIVE=worker`, no port mappings.
- [x] `order-processor-service` · `desiredCount` 1 · no load balancer, no target group.
      Confirmed healthy in `/ecs/order-processor`:
      `The following 1 profile is active: "worker"` and `sqsListenerEndpointContainer#0 started`,
      with Secrets Manager and Hikari both connecting — which proves the task role works.
- [ ] **Not done — the actual verification.** Run the producer locally with the **`dev` profile
      only** so the laptop enqueues and ECS consumes:

      .\scripts\redis-tunnel.ps1                              # B
      .\mvnw spring-boot:run "-Dspring-boot.run.profiles=dev" # C — no ",worker"
      .\scripts\place-order.ps1                               # D

      C must show `1 profile is active: "dev"` and **no** `sqsListenerEndpointContainer` line —
      that absence is what hands the message to ECS. Then watch `/ecs/order-processor` for
      `Received order … from OrderQueue` → `confirmed, 2 line(s) deducted`.

> ⚠️ **The gate cannot be run the way it was originally written.** The ALB is internal and the
> HTTP API is deferred, so nothing outside the VPC can reach the deployed `POST /orders`.
> Enqueueing from a local `dev`-only producer proves the same thing: the *consumer* half runs
> entirely in the cloud, which is what Block 2 is about. The producer being local is incidental.
>
> ⚠️ Run **no** local worker during this. Two consumers race for the same message and you will
> not know which one did the work. Either drop `,worker` locally (above) or set the ECS service
> to `desiredCount=0` — never both consuming at once.
>
> ⚠️ No ALB means **no health check**. A crash-looping worker is completely silent; the log
> group is the only window into it.

**Gate:** an order reaches `CONFIRMED` with the *consumer* entirely in ECS. **Not yet run.**

---

## Block 3 — SNS + Lambda PushSender  ·  *Week 4, half*

Everything is built and wired. **Nothing has been run end to end yet** — the drills and the
deploy are all that is left.

- [x] SNS topic `OrderEvents` — `arn:aws:sns:ap-northeast-1:246168591341:OrderEvents`.
- [x] **Lambda `PushSender`** (Python 3.14, console editor) subscribed to the topic. It logs
      the notification to CloudWatch — no FCM/APNs, no mobile app. The **Lambda console's
      Add trigger** created both the subscription *and* the `lambda:InvokeFunction` resource
      policy. Subscribing from the SNS side can leave that permission missing, and SNS then
      drops every delivery with `AccessDenied` while the topic still looks correctly wired.
- [x] `sns:Publish` on the worker task role — its own policy `ecs-orderprocessor-sns`, scoped
      to the topic ARN, attached alongside `ecs-orderprocessor-sqs`.
- [x] Publish from the **listener**, after `processOrder` / `markFailed` return — the same
      after-the-commit rule the controller already follows for the enqueue. Publishing inside
      `processOrder` means a rollback can emit `ORDER_CONFIRMED` for an order that never was.
- [x] `ORDER_CONFIRMED` / `ORDER_FAILED` in a **message attribute** as well as the body —
      filter policies can only read attributes. Derived as `"ORDER_" + status`, so the event
      type cannot drift from the status that was persisted.
- [x] `processOrder` returns `String` instead of `void`. **The easiest thing here to miss:** it
      returns normally both when it confirms an order *and* when it skips a non-`PENDING` one,
      so with `void` a redelivered `FAILED` order publishes `ORDER_CONFIRMED`. The listener now
      publishes what the row actually says.
- [ ] **Run the drills locally** (`dev,worker`): happy → `ORDER_CONFIRMED`, out-of-stock →
      `ORDER_FAILED`, in the app log *and* in `/aws/lambda/PushSender`.
- [ ] Rebuild → new `order-processor` task def revision → redeploy.

> ⚠️ Scale `order-processor-service` to `desiredCount 0` before testing locally, or the ECS
> task races the laptop for the message and the publish line lands in `/ecs/order-processor`
> instead of your terminal.
>
> 💬 A failed publish is caught and logged, not rethrown. The status write has already
> committed, so failing the message would DLQ an order that processed correctly — the DLQ
> would be lying about what is broken. The cost is that a lost notification is invisible.
> Asked how to make "commit and notify" atomic, the answer is a **transactional outbox**:
> write the event to a table inside the same transaction, and let a poller publish it.
>
> 🔭 The publish side uses `dataType` / `stringValue`; the Lambda reads `Type` / `Value`.
> Same data — SNS renames the fields when it builds the envelope.

**Correction to the original plan:** attaching `sns:Publish` needed **no** redeploy. IAM
policies are evaluated per API call, so it took effect on the running task immediately. The
rebuild is owed for the *code* change — a separate thing that happens to land at the same time.

**Gate:** placing an order produces a CloudWatch log line from the Lambda. **Not yet run.**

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
