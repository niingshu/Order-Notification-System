# PushSender

SNS-triggered push notification stub. Recovered from the AWS console on 2026-08-26
before the account teardown — this code never lived in the repo, it was authored inline.

## Deployment config (as it ran)

| Setting | Value |
|---|---|
| Runtime | python3.14 |
| Handler | `lambda_function.lambda_handler` |
| Memory | 128 MB |
| Timeout | 3s |
| Trigger | SNS topic `OrderEvents` |

## How it fit

`OrderProcessor` publishes `{orderId, status}` to `OrderEvents` with an `eventType`
message attribute. SNS fans that out and invokes this function — the Lambda never
polls or calls SNS itself. The handler loops `event["Records"]` because SNS can batch.

Real push delivery (FCM/APNs) was out of scope; this logs what it would have sent.
