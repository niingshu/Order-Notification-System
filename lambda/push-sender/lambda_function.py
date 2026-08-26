import json

def lambda_handler(event, context):
    for record in event["Records"]:
        sns = record["Sns"]
        # the topic's message body arrives as a JSON string inside the SNS envelope
        body = json.loads(sns["Message"])
        event_type = sns["MessageAttributes"]["eventType"]["Value"]
        print(f"PUSH [{event_type}] order={body['orderId']} status={body['status']}")
    return {"statusCode": 200}
