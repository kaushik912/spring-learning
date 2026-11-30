# Resource group, app identity, registry, Container Apps.
# Identity model: ONE user-assigned managed identity used by the app for everything
# (ACR pull, PostgreSQL login, Blob, Service Bus). No keys, passwords or connection strings.

resource "random_string" "suffix" {
  length  = 5
  upper   = false
  special = false
}

locals {
  suffix = random_string.suffix.result
}

resource "azurerm_resource_group" "rg" {
  name     = "product-catalog-${local.suffix}-rg"
  location = var.location
}

resource "azurerm_user_assigned_identity" "app" {
  name                = "id-product-catalog"
  resource_group_name = azurerm_resource_group.rg.name
  location            = var.location
}

# ---------- Container Registry ----------
resource "azurerm_container_registry" "acr" {
  name                = "acrcatalog${local.suffix}"
  resource_group_name = azurerm_resource_group.rg.name
  location            = var.location
  sku                 = "Basic"
}

resource "azurerm_role_assignment" "app_acr_pull" {
  scope                = azurerm_container_registry.acr.id
  role_definition_name = "AcrPull"
  principal_id         = azurerm_user_assigned_identity.app.principal_id
}

# ---------- Logs ----------
resource "azurerm_log_analytics_workspace" "law" {
  name                = "law-catalog-${local.suffix}"
  resource_group_name = azurerm_resource_group.rg.name
  location            = var.location
  sku                 = "PerGB2018"
  retention_in_days   = 30
}

# ---------- Container Apps ----------
resource "azurerm_container_app_environment" "env" {
  name                       = "cae-catalog-${local.suffix}"
  resource_group_name        = azurerm_resource_group.rg.name
  location                   = var.location
  logs_destination           = "log-analytics"
  log_analytics_workspace_id = azurerm_log_analytics_workspace.law.id
}

resource "azurerm_container_app" "api" {
  count                        = var.deploy_app ? 1 : 0
  name                         = "ca-product-catalog"
  resource_group_name          = azurerm_resource_group.rg.name
  container_app_environment_id = azurerm_container_app_environment.env.id
  revision_mode                = "Single"

  identity {
    type         = "UserAssigned"
    identity_ids = [azurerm_user_assigned_identity.app.id]
  }

  registry {
    server   = azurerm_container_registry.acr.login_server
    identity = azurerm_user_assigned_identity.app.id
  }

  ingress {
    external_enabled = true
    target_port      = 8080
    traffic_weight {
      percentage      = 100
      latest_revision = true
    }
  }

  template {
    min_replicas = 1 # keep 1 warm: the Service Bus consumer runs inside the app
    max_replicas = 1

    container {
      name   = "api"
      image  = "${azurerm_container_registry.acr.login_server}/product-catalog-api:${var.image_tag}"
      cpu    = 0.5
      memory = "1Gi"

      env {
        name  = "SPRING_PROFILES_ACTIVE"
        value = "azure"
      }
      env {
        name  = "AZURE_CLIENT_ID" # DefaultAzureCredential + Postgres JDBC plugin use this managed identity
        value = azurerm_user_assigned_identity.app.client_id
      }
      env {
        name  = "POSTGRES_JDBC_URL"
        value = "jdbc:postgresql://${azurerm_postgresql_flexible_server.pg.fqdn}:5432/${azurerm_postgresql_flexible_server_database.catalog.name}?sslmode=require"
      }
      env {
        name  = "POSTGRES_USER" # Entra principal name registered as PG admin
        value = azurerm_user_assigned_identity.app.name
      }
      env {
        name  = "BLOB_ENDPOINT"
        value = azurerm_storage_account.st.primary_blob_endpoint
      }
      env {
        name  = "SERVICEBUS_NAMESPACE"
        value = "${azurerm_servicebus_namespace.sb.name}.servicebus.windows.net"
      }

      startup_probe {
        transport               = "HTTP"
        port                    = 8080
        path                    = "/actuator/health"
        failure_count_threshold = 10 # JVM + DB token fetch can take ~30s on 0.5 vCPU
      }
      liveness_probe {
        transport = "HTTP"
        port      = 8080
        path      = "/actuator/health"
      }
    }
  }

  depends_on = [
    azurerm_role_assignment.app_acr_pull,
    azurerm_role_assignment.app_blob,
    azurerm_role_assignment.app_sb_send,
    azurerm_role_assignment.app_sb_receive,
    azurerm_postgresql_flexible_server_active_directory_administrator.app,
  ]
}
