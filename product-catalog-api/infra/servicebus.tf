# ---------- Service Bus (ProductCreated events) ----------
# Standard tier: needed for topics. SAS keys disabled: Entra roles only.

resource "azurerm_servicebus_namespace" "sb" {
  name                = "sb-catalog-${local.suffix}"
  resource_group_name = azurerm_resource_group.rg.name
  location            = var.location
  sku                 = "Standard"
  local_auth_enabled  = false
}

resource "azurerm_servicebus_topic" "events" {
  name         = "product-events"
  namespace_id = azurerm_servicebus_namespace.sb.id

  # Same MessageId within 10 min = dropped. The app sets MessageId = product-created-<id>,
  # so a retried send doesn't create a duplicate event.
  requires_duplicate_detection            = true
  duplicate_detection_history_time_window = "PT10M"
}

# One subscription = one consumer group. Add more subscriptions for more independent consumers.
resource "azurerm_servicebus_subscription" "audit" {
  name                                 = "audit"
  topic_id                             = azurerm_servicebus_topic.events.id
  max_delivery_count                   = 3 # after 3 failed attempts -> dead-letter queue
  lock_duration                        = "PT30S"
  dead_lettering_on_message_expiration = true
}

resource "azurerm_role_assignment" "app_sb_send" {
  scope                = azurerm_servicebus_topic.events.id
  role_definition_name = "Azure Service Bus Data Sender"
  principal_id         = azurerm_user_assigned_identity.app.principal_id
}

resource "azurerm_role_assignment" "app_sb_receive" {
  scope                = azurerm_servicebus_topic.events.id
  role_definition_name = "Azure Service Bus Data Receiver"
  principal_id         = azurerm_user_assigned_identity.app.principal_id
}
