variable "github_sub_prefix" {
  type = string
  validation {
    condition     = can(regex("^repo:[A-Za-z0-9-]+@[0-9]+/[A-Za-z0-9_.-]+@[0-9]+$", var.github_sub_prefix))
    error_message = "Dùng repo:<owner>@<owner_id>/<repo>@<repo_id> với cả hai ID dạng số."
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
