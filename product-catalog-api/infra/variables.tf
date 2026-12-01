variable "location" {
  description = "Region for everything except PostgreSQL."
  type        = string
  default     = "eastus2"
}

variable "postgres_location" {
  description = <<-EOT
    PostgreSQL Flexible Server region. Trial subscriptions are blocked in many regions
    (eastus2, eastus, westus2, southcentralus, westeurope, southindia as of 2026-11).
    Check: az postgres flexible-server list-skus -l <region> --query "[0].reason" -o tsv  (empty = allowed)
  EOT
  type        = string
  default     = "centralus"
}

variable "deploy_app" {
  description = "Step 1: false (create infra + ACR). Build the image. Step 2: true (create the Container App)."
  type        = bool
  default     = false
}

variable "image_tag" {
  description = "Tag of product-catalog-api in ACR that the Container App runs."
  type        = string
  default     = "v1"
}

variable "my_ip_cidr" {
  description = "Optional: your public IP (x.x.x.x/32) to reach PostgreSQL from your laptop. Get it: curl -s ifconfig.me"
  type        = string
  default     = null
}
