# ---------- Azure Database for PostgreSQL (Flexible Server) ----------
# Entra-only auth (password auth OFF): the app logs in with a token from its managed identity.

resource "azurerm_postgresql_flexible_server" "pg" {
  name                          = "pg-catalog-${local.suffix}"
  resource_group_name           = azurerm_resource_group.rg.name
  location                      = var.postgres_location # may differ from the rest (trial region limits)
  version                       = "16"
  sku_name                      = "B_Standard_B1ms" # burstable, cheapest
  storage_mb                    = 32768
  backup_retention_days         = 7
  public_network_access_enabled = true # lab: firewall-restricted. Private access is shown in azure-ai-lab.

  authentication {
    active_directory_auth_enabled = true
    password_auth_enabled         = false
    tenant_id                     = data.azurerm_client_config.me.tenant_id
  }

  lifecycle {
    ignore_changes = [zone] # Azure picks a zone; don't fight it on later applies
  }
}

resource "azurerm_postgresql_flexible_server_database" "catalog" {
  name      = "catalog"
  server_id = azurerm_postgresql_flexible_server.pg.id
  charset   = "UTF8"
  collation = "en_US.utf8"
}

# Lets Azure-hosted services (incl. Container Apps) connect. Lab trade-off: this allows ANY
# Azure service, not just ours. Production: VNet integration + private access instead.
resource "azurerm_postgresql_flexible_server_firewall_rule" "azure_services" {
  name             = "allow-azure-services"
  server_id        = azurerm_postgresql_flexible_server.pg.id
  start_ip_address = "0.0.0.0"
  end_ip_address   = "0.0.0.0"
}

resource "azurerm_postgresql_flexible_server_firewall_rule" "me" {
  count            = var.my_ip_cidr == null ? 0 : 1
  name             = "allow-my-ip"
  server_id        = azurerm_postgresql_flexible_server.pg.id
  start_ip_address = cidrhost(var.my_ip_cidr, 0)
  end_ip_address   = cidrhost(var.my_ip_cidr, 0)
}

# The app identity is an Entra admin, so it can create its tables (ddl-auto=update).
# Lab shortcut: production would use a separate, least-privilege role per app.
resource "azurerm_postgresql_flexible_server_active_directory_administrator" "app" {
  server_name         = azurerm_postgresql_flexible_server.pg.name
  resource_group_name = azurerm_resource_group.rg.name
  tenant_id           = data.azurerm_client_config.me.tenant_id
  object_id           = azurerm_user_assigned_identity.app.principal_id
  principal_name      = azurerm_user_assigned_identity.app.name
  principal_type      = "ServicePrincipal"
}
