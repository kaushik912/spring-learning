# Deploy product-catalog-api to Azure: walkthrough

What you get:

| Piece | Azure service | How the app reaches it |
|---|---|---|
| Runs the app | **Container Apps** | image pulled from **ACR** with managed identity |
| Products table | **PostgreSQL Flexible Server** | Entra token from managed identity (no password) |
| Product images | **Blob Storage** | managed identity, `Storage Blob Data Contributor` |
| `ProductCreated` events | **Service Bus** topic + subscription | managed identity, Data Sender / Receiver |

One user-assigned managed identity does all of it. No keys, passwords or connection strings exist anywhere
(storage account keys and Service Bus SAS are disabled).

## Step 0: Prereqs
```bash
az login
export ARM_SUBSCRIPTION_ID=$(az account show --query id -o tsv)
# first time on a subscription only:
for p in Microsoft.App Microsoft.DBforPostgreSQL Microsoft.ServiceBus Microsoft.Storage Microsoft.ContainerRegistry Microsoft.OperationalInsights; do
  az provider register -n $p
done
cd ~/github_projs/spring-learning/product-catalog-api
```

## Step 1: Create the infrastructure (no app yet)
```bash
terraform -chdir=infra init
terraform -chdir=infra apply            # deploy_app=false by default
```
Takes ~10 min (PostgreSQL is the slow one).

## Step 2: Build the image in ACR (no local Docker)
```bash
ACR=$(terraform -chdir=infra output -raw acr_name)
az acr build -r $ACR -t product-catalog-api:v1 .
```

## Step 3: Create the Container App
```bash
terraform -chdir=infra apply -var deploy_app=true
URL=$(terraform -chdir=infra output -raw app_url)
curl -s $URL/actuator/health
```
If health isn't `UP` yet, wait a minute (role assignments take time to propagate) and check logs:
```bash
RG=$(terraform -chdir=infra output -raw resource_group)
az containerapp logs show -g $RG -n ca-product-catalog --tail 50
```

## Step 4: Try it
```bash
# Create a product -> row in PostgreSQL + ProductCreated on Service Bus
curl -s -X POST $URL/products -H 'Content-Type: application/json' \
  -d '{"name":"Widget","description":"demo","price":9.99}'

# Logs should show: "Consumed ProductCreated id=1 name=Widget ..."
az containerapp logs show -g $RG -n ca-product-catalog --tail 20 | grep ProductCreated

# Upload + download an image -> Blob Storage
cp /path/to/any.png /tmp/logo.png   # any local png/jpeg
curl -s -X PUT $URL/products/1/image -H 'Content-Type: image/png' --data-binary @/tmp/logo.png
curl -s $URL/products/1/image -o /tmp/back.png && ls -l /tmp/back.png

# Dead-letter demo: name contains "poison" -> consumer throws 3x -> message goes to the DLQ
curl -s -X POST $URL/products -H 'Content-Type: application/json' \
  -d '{"name":"poison pill","price":1}'
SB=$(terraform -chdir=infra output -raw servicebus_namespace)
az servicebus topic subscription show -g $RG --namespace-name $SB --topic-name product-events -n audit \
  --query "countDetails.deadLetterMessageCount"     # -> 1 after ~a minute
```

## Step 5: Tear down
```bash
terraform -chdir=infra destroy -var deploy_app=true
```
Cost while running: PostgreSQL B1ms + Service Bus Standard + 1 always-on Container App replica. Destroy when done.

## Interview talking points
- **Passwordless everywhere.** PostgreSQL uses Entra auth (password auth off); the JDBC auth plugin swaps the managed identity for a token. Storage keys and Service Bus SAS are disabled.
- **Least privilege by role.** Sender/Receiver are separate roles; Blob access is data-plane only.
- **Service Bus vs Kafka.** Topic + subscriptions ≈ pub/sub with competing consumers per subscription. Peek-lock ≈ manual ack. `max_delivery_count=3` + DLQ handles poison messages. Duplicate detection (MessageId) gives idempotent sends. Kafka is a replayable log; Service Bus is a broker that deletes on complete.
- **Known gap, on purpose:** saving to the DB and publishing to Service Bus aren't atomic. If the send fails, the event is lost (it's logged). Fix: transactional outbox (see `../outbox-demo`).
- **Lab trade-offs vs production:** PostgreSQL uses public access + "allow Azure services" firewall (prod: VNet + private access, see `cloud-practice/azure-ai-lab`); the app identity is a PG admin (prod: separate least-privilege role); local Terraform state (prod: remote backend with locking).
- **Local dev unchanged:** without the `azure` profile the app uses H2 + in-memory image store + log-only publisher, so `./mvnw test` never touches Azure.
