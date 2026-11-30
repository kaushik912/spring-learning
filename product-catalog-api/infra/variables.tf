variable "location" {
  description = "Region. If PostgreSQL Flexible Server is restricted on your subscription here, try another (e.g. centralus)."
  type        = string
  default     = "eastus2"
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
