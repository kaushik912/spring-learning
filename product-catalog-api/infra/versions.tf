terraform {
  required_version = ">= 1.6"
  required_providers {
    azurerm = {
      source  = "hashicorp/azurerm"
      version = "~> 4.0"
    }
    random = {
      source  = "hashicorp/random"
      version = "~> 3.6"
    }
  }
}

# Auth: your `az login` session. Set ARM_SUBSCRIPTION_ID first (see AZURE.md).
provider "azurerm" {
  features {
    storage {
      # Don't read static-website / queue properties over the Storage data plane (we use neither).
      # Without this, refresh fails with 404 ResourceNotFound on "static website properties".
      data_plane_available = false
    }
  }

  # Storage account keys are disabled (shared_access_key_enabled = false), so the provider must
  # use Entra ID (your az login) for Storage data-plane calls. Without this: 403 KeyBasedAuthenticationNotPermitted.
  storage_use_azuread = true
}

data "azurerm_client_config" "me" {}
