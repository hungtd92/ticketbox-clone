variable "github_repo" {
  type = string
  validation {
    condition     = can(regex("^[A-Za-z0-9-]+/[A-Za-z0-9_.-]+$", var.github_repo))
    error_message = "Dùng owner/repo."
  }
}
variable "budget_email" {
  type      = string
  sensitive = true
}
variable "lab_zone_id" {
  type = string
  validation {
    condition     = can(regex("^Z[A-Z0-9]+$", var.lab_zone_id))
    error_message = "Dùng ID zone không có tiền tố đường dẫn."
  }
}
variable "create_trail" {
  type    = bool
  default = false
}
