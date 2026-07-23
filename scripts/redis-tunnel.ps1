# Dev-only: opens the laptop -> SSM -> bastion -> ElastiCache tunnel.
# Leave this running in its own terminal; the app then reaches Redis at localhost:6379.
# Production (ECS) connects to the endpoint directly inside the VPC -- no tunnel there.

# The AWS CLI hands the session off to session-manager-plugin.exe, which it finds via PATH.
# Terminals opened before the plugin was installed hold a stale PATH copy, so re-read the
# master copy from the registry first -- makes this script work in ANY terminal, IDE or not.
$env:Path = [Environment]::GetEnvironmentVariable('Path','Machine') + ';' +
            [Environment]::GetEnvironmentVariable('Path','User')

aws ssm start-session `
  --target i-00aca1a98838076af `
  --document-name AWS-StartPortForwardingSessionToRemoteHost `
  --parameters host="order-notification-redis.zkg3hp.ng.0001.apne1.cache.amazonaws.com",portNumber="6379",localPortNumber="6379"
