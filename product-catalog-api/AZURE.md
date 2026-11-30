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
export AZURE_CONFIG_DIR=$HOME/.azure-wsl        # WSL: ~/.azure is a read-only symlink to Windows (see gotchas)
az login --tenant <tenant-id> --use-device-code # open the URL, enter the code
az account show -o table                        # check: State=Enabled, right subscription
export ARM_SUBSCRIPTION_ID=$(az account show --query id -o tsv)
# first time on a subscription only:
for p in Microsoft.App Microsoft.DBforPostgreSQL Microsoft.ServiceBus Microsoft.Storage Microsoft.ContainerRegistry Microsoft.OperationalInsights; do
  az provider register -n $p
done
cd ~/github_projs/spring-learning/product-catalog-api
```

### Login gotchas (hit in `cloud-practice/azure-ai-lab`, see its GUIDE.md appendix)
Use the same `AZURE_CONFIG_DIR` in every shell (Terraform, `az`, scripts), or one shell will say you're logged out.

| Symptom | Cause | Fix |
|---|---|---|
| `[Errno 30] Read-only file system: ~/.azure/azureProfile.json` | in WSL `~/.azure` is a symlink to the Windows folder | `export AZURE_CONFIG_DIR=$HOME/.azure-wsl` |
| `AADSTS530035` "blocked by security defaults" | personal (outlook.com) account can't satisfy the tenant's MFA policy | best: create a native tenant user (`labadmin@<tenant>.onmicrosoft.com`) with **Owner** on the subscription and log in as that. Quick lab-only workaround: Entra ID → Properties → Security defaults → Disabled (**turn it back on after**). Or use Cloud Shell |
| "Selected user account does not exist in tenant 'Microsoft Services'" | personal account defaulted to the wrong tenant | always `az login --tenant <tenant-id>` |
| `AADSTS900144 ... 'client_id'` | sign-in URL got truncated when copied | use `--use-device-code` |
| `az login` opens a folder (e.g. OneDrive) instead of a browser | WSL has no default browser | `--use-device-code`, or `export BROWSER=wslview` (`sudo apt install wslu`) |
| "No subscriptions found" | free trial not activated yet | sign up at azure.microsoft.com/free |
| "Please run 'az login'" after a while | session expired, or `az logout` ran in another shell sharing the same `AZURE_CONFIG_DIR` | log in again |
| Terraform `401`/`403` or "subscription not found" | `ARM_SUBSCRIPTION_ID` not exported in this shell, or logged into another tenant | re-run the `export` lines above |

### Terraform gotchas (hit on first deploy, already fixed in `infra/`)
| Symptom | Cause | Fix (already in the code) |
|---|---|---|
| `403 KeyBasedAuthenticationNotPermitted` on the storage account | account keys are disabled, but the provider used a key to check the Blob service | `storage_use_azuread = true` in the provider block |
| `404 ResourceNotFound` "retrieving static website properties" | provider reads optional static-website/queue settings over the data plane | `features { storage { data_plane_available = false } }` (we use neither feature) |
| PostgreSQL `ParameterOutOfRange: 'Version' should be in: []` | free trial is blocked from PostgreSQL in that region (empty list = no capacity) | PostgreSQL has its own `postgres_location` (default `centralus`); rest stays in `location` |
| `terraform apply` sits silently before any "Creating..." | provider auto-registers ~70 resource providers on start | `export ARM_RESOURCE_PROVIDER_REGISTRATIONS=none` (you registered the needed ones in Step 0) |
| Storage account shows "must be replaced" after a failed apply | Terraform marked it *tainted* when creation half-failed | expected: let it replace |

Check which regions allow PostgreSQL on your subscription (empty reason = allowed):
```bash
for r in centralus westus3 northcentralus canadacentral eastus2; do
  printf "%-16s %s\n" $r "$(az postgres flexible-server list-skus -l $r --query '[0].reason' -o tsv)"
done
```

**Free-trial gotcha for Step 2:** free trials block ACR Tasks, so `az acr build` fails with `TasksOperationsNotAllowed`. Use Step 2 **Option B** (local Docker), or upgrade to pay-as-you-go (remaining credit still applies).

## Step 1: Create the infrastructure (no app yet)
```bash
terraform -chdir=infra init
terraform -chdir=infra apply            # deploy_app=false by default
```
Takes ~10 min (PostgreSQL is the slow one).

## Step 2: Build and push the image
```bash
ACR=$(terraform -chdir=infra output -raw acr_name)
```

**Option A: build in Azure (no local Docker).** Needs a pay-as-you-go subscription (blocked on free trial).
```bash
az acr build -r $ACR -t product-catalog-api:v1 .
```

**Option B: build locally with Docker (free trial OK, no extra cost).** Start Docker first.
```bash
az acr login -n $ACR                                          # docker login using your az session
docker build -t $ACR.azurecr.io/product-catalog-api:v1 .
docker push $ACR.azurecr.io/product-catalog-api:v1
az acr repository show-tags -n $ACR --repository product-catalog-api -o table   # expect: v1
```
Stop Docker again afterwards if you keep it off.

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
