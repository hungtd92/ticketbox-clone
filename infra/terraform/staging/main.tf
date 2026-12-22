terraform {
  required_version = "= 1.17.3"
  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "= 6.42.0"
    }
  }
}

provider "aws" {
  region = "ap-southeast-1"
  default_tags {
    tags = { project = "vehub", env = "stg", stack = "staging" }
  }
}

variable "vps_ipv4" {
  type      = string
  sensitive = true
  validation {
    condition     = can(cidrnetmask("${var.vps_ipv4}/32"))
    error_message = "Cần IPv4 VPS."
  }
}
variable "oidc_provider_enabled" {
  type    = bool
  default = false
}
data "aws_route53_zone" "lab" {
  name         = "lab.lukeiscoder.com."
  private_zone = false
}
data "aws_caller_identity" "current" {}
locals {
  account = data.aws_caller_identity.current.account_id
  issuer  = "https://${aws_s3_bucket.discovery.bucket_regional_domain_name}"
  host    = trimprefix(local.issuer, "https://")
}
resource "aws_route53_record" "staging" {
  for_each = toset(["vehub-stg", "vehub-checkin-stg", "vehub-pay-stg"])
  zone_id  = data.aws_route53_zone.lab.zone_id
  name     = "${each.key}.lab.lukeiscoder.com"
  type     = "A"
  ttl      = 300
  records  = [var.vps_ipv4]
}
resource "aws_s3_bucket" "discovery" {
  bucket_prefix = "vehub-stg-oidc-"
}
resource "aws_s3_bucket_public_access_block" "discovery" {
  #checkov:skip=CKV_AWS_54:IAM must read discovery and JWKS anonymously via the two exact object ARNs.
  #checkov:skip=CKV_AWS_56:Public HTTPS reads are required for OIDC only. Both ACL controls stay enabled.
  bucket                  = aws_s3_bucket.discovery.id
  block_public_acls       = true
  ignore_public_acls      = true
  block_public_policy     = false
  restrict_public_buckets = false
}
resource "aws_s3_bucket_policy" "discovery" {
  depends_on = [aws_s3_bucket_public_access_block.discovery]
  bucket     = aws_s3_bucket.discovery.id
  policy = jsonencode({ Version = "2012-10-17", Statement = [
    { Effect = "Deny", Principal = "*", Action = "s3:*", Resource = [aws_s3_bucket.discovery.arn, "${aws_s3_bucket.discovery.arn}/*"], Condition = { Bool = { "aws:SecureTransport" = "false" } } },
    { Effect = "Allow", Principal = "*", Action = "s3:GetObject", Resource = [for key in [".well-known/openid-configuration", "jwks"] : "${aws_s3_bucket.discovery.arn}/${key}"] }
  ] })
}
output "issuer_url" {
  value = local.issuer
}
output "bucket_name" {
  value = aws_s3_bucket.discovery.bucket
}
