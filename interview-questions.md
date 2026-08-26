# Interview Study Questions — Order Notification System

Grouped by design topic, not AWS service. Each section is a question the architecture answers — the bullet points are the angles an interviewer would probe.

---

## How does a user go from "I have a password" to "my API call is authorized"?

- Walk through sign-up end to end: email + password → UNCONFIRMED → confirmation code → CONFIRMED. At which step does Cognito store the password hash, and can an UNCONFIRMED user reach `POST /orders`?
- Trace a login: browser → Cognito Hosted UI → authorization code redirect → code-for-tokens exchange. Why the redirect dance instead of just POSTing credentials? What is SRP doing that keeps the password off the wire?
- After login the browser has an access token. On the next `POST /orders` with `Authorization: Bearer <token>`, walk through every validation step API Gateway performs — and explain at what point Cognito gets called. (It doesn't — that's the whole point of a JWT.)

## Why are JWTs stateless, and what's the tradeoff?

- A JWT is `header.payload.signature` signed with RS256. Why asymmetric (RS256) instead of symmetric (HS256) when the goal is "API Gateway verifies without calling Cognito"?
- The frontend deletes tokens on logout, but the access token is still cryptographically valid until `exp`. An employee is fired and the JWT has 55 minutes left — what are your options to block access immediately?
- **Access token** vs **ID token** — the ID token is for the client, the access token is for the API. Why is validating an ID token at your API a bug?

## Why does Cognito issue three tokens, and what is each one for?

- ID, Access, Refresh — which one does the API Gateway authorizer validate, and why not the other two?
- The access token expires in 1 minute. Walk through **silent refresh**: refresh token → Cognito token endpoint → new access token, no login screen. What happens when the refresh token itself expires?
- **User Pool** vs **Identity Pool** — which one does this project use, and why does that mean Cognito never hands out AWS credentials directly?

## Why does the API return 202 instead of processing the order synchronously?

- What happens to the user experience when the answer is "accepted, we'll get back to you"? What would break if the API did inventory deduction inline before responding?
- If 500 orders arrive in 1 second but the processor handles 50/s, what happens in the sync model vs. the queue model? (Backpressure and load leveling.)
- The SQS message is just `{orderId}`, not the full order payload. What problems would you hit if the message carried all the item data instead of a pointer? (Claim-check pattern.)

## How does the system prevent selling more stock than exists?

- Why `UPDATE products SET stock = stock - ? WHERE stock >= ?` instead of reading stock first, checking in code, then updating? Draw out the race in the check-then-act pattern.
- Why `SELECT ... FOR UPDATE` on the order row — what happens if two workers pick up the same orderId from SQS without it?
- Why does `markFailed` run in its **own** transaction? What state is the database in when `processOrder`'s transaction has already rolled back?

## What makes the worker safe under at-least-once delivery?

- SQS redelivers a message for an order that's already CONFIRMED. Walk through what happens — where exactly does the PENDING guard stop the duplicate?
- Why does an infra error (DB timeout) skip `delete_message` while `InsufficientStockError` doesn't? What would happen if you deleted the message on a DB timeout?
- The processor crashes after `UPDATE orders SET status='CONFIRMED'` but before `sns.publish(...)`. The order is confirmed, no notification goes out. How would you detect and fix this?

## Why fan out through SNS instead of calling each downstream directly?

- What breaks if OrderProcessor published straight into EmailQueue and invoked Lambda itself? What changes when you want to add a third subscriber next month?
- What's a **filter policy** — could it route `ORDER_FAILED` to email only, not push? Who owns the filter, the publisher or the subscriber?
- SES is down and the Email Worker is crashing. Does that affect the Lambda PushSender at all? Trace the failure isolation — where does the independence come from?

## When do you pick Lambda vs. ECS?

- PushSender is Lambda; Email Worker is ECS. Apply the rule of thumb — trigger-based/stateless/short-burst vs. long-running/stateful — and explain why each one fits.
- What's a **cold start**, and why is it a non-issue for push notifications but would matter for an order-processing API?
- Lambda has a 15-min execution cap and 10GB memory limit. Why don't those matter for PushSender but would for OrderProcessor?

## What is cache-aside, and what can go wrong with it?

- Walk through cache-aside step by step: the read path (check Redis → miss → query DB → populate cache) and the invalidation path (DB write → delete cache key).
- Why does the cache hold only `(id, name, price)` and not `stock`? What's the danger of caching a fast-changing value?
- Invalidate **before** vs **after** the DB commit — which is correct, and what race does the wrong order create?

## What happens when things fail, and how do you know?

- Visibility timeout is 60s. What happens if the processor takes 90s (double processing)? What if it crashes at 2s (58s wait before retry on a dead worker)?
- A message hits `maxReceiveCount: 3` and lands in the DLQ. Why 3 and not 1 or 10? Once it's there, how do you replay it — and what has to be true about the message format for replay to be safe?
- What does **distributed tracing** (X-Ray) show across API Gateway → ECS → SQS → SNS → Lambda that per-service logs don't? When a user says "my order is stuck," how would you use a trace vs. grep?

## How does the request get from the internet into a container inside the VPC?

- API Gateway is a public AWS-managed service. The ALB is internal, inside the VPC. What's a **VPC Link**, and why is it needed to bridge that gap?
- Why can a REST API (v1) only target an NLB, while an HTTP API (v2) can target an ALB? What does this mean for this project's setup?
- The ALB is `internal`, not internet-facing. `desiredCount` is 1. What does the ALB give you right now besides routing — and what changes at `desiredCount: 2`?

## Why Fargate, and how does the deployment pipeline work?

- Why Fargate over EC2-backed ECS — what are you trading away (instance control, GPU, per-second pricing) for what (no AMI patching, no capacity planning)?
- The task definition pins the image by **digest**, not tag. Why — and what could go wrong if you deployed `latest`?
- Order API and OrderProcessor share one Docker image differentiated by `@Profile("worker")`. Why is that better than two codebases? What are the downsides?

## Why Secrets Manager instead of environment variables?

- What's the security difference between a secret in Secrets Manager vs. an env var in the task definition? Who can see each one, and where does each show up in logs?
- A secret rotates — does the running ECS task pick up the new value automatically, or does it need a redeploy?
- If Secrets Manager is unreachable at boot, what happens to the Spring app?

## How much does this cost, and what breaks at scale?

- Estimate the monthly bill at 100 orders/day: RDS, ElastiCache, 2 Fargate tasks, SQS, SNS, Lambda, ALB. Which service dominates?
- If traffic grew 100x overnight, which component breaks first — the single-task ECS service, the database, SQS throughput, or something else?
- Lambda PushSender at 10,000 invocations/day vs. a minimum Fargate task running 24/7 — calculate both. Which is cheaper and by how much?
