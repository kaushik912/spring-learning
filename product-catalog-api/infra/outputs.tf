output "resource_group" { value = azurerm_resource_group.rg.name }
output "acr_login_server" { value = azurerm_container_registry.acr.login_server }
output "acr_name" { value = azurerm_container_registry.acr.name }
output "postgres_fqdn" { value = azurerm_postgresql_flexible_server.pg.fqdn }
output "storage_account" { value = azurerm_storage_account.st.name }
output "servicebus_namespace" { value = azurerm_servicebus_namespace.sb.name }
output "app_url" {
  value = try("https://${azurerm_container_app.api[0].ingress[0].fqdn}", null)
}
