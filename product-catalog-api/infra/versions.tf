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
  features {}
}

data "azurerm_client_config" "me" {}
