terraform {
  required_version = "= 1.17.3"
  required_providers {
    random = {
      source  = "hashicorp/random"
      version = "= 3.7.2"
    }
    aws = {
      source  = "hashicorp/aws"
      version = "= 6.42.0"
    }
  }
}

provider "aws" {
  region = "ap-southeast-1"
  default_tags {
    tags = { project = "vehub", env = "shared", stack = "bootstrap" }
  }
}

data "aws_caller_identity" "current" {}
locals {
  account = data.aws_caller_identity.current.account_id
}

data "aws_route53_zone" "existing" {
  zone_id = var.lab_zone_id
}
import {
  to = aws_route53_zone.lab
  id = var.lab_zone_id
}
resource "aws_route53_zone" "lab" {
  name = "lab.lukeiscoder.com"
  lifecycle {
    prevent_destroy = true
    ignore_changes  = [comment]
    precondition {
      condition     = trimsuffix(data.aws_route53_zone.existing.name, ".") == "lab.lukeiscoder.com" && !data.aws_route53_zone.existing.private_zone
      error_message = "Cần public zone lab.lukeiscoder.com đã tồn tại."
    }
  }
}

resource "aws_ecr_repository" "app" {
  for_each             = toset(["backend", "mock-payment", "web", "checkin"])
  name                 = "vehub/${each.key}"
  image_tag_mutability = "IMMUTABLE"
  image_scanning_configuration {
    scan_on_push = true
  }
  encryption_configuration {
    encryption_type = "KMS"
  }
}
resource "aws_ecr_lifecycle_policy" "app" {
  for_each   = aws_ecr_repository.app
  repository = each.value.name
  policy = jsonencode({ rules = [
    { rulePriority = 1, description = "Expire untagged after one day", selection = { tagStatus = "untagged", countType = "sinceImagePushed", countUnit = "days", countNumber = 1 }, action = { type = "expire" } },
    { rulePriority = 2, description = "Keep twenty newest tagged images", selection = { tagStatus = "tagged", tagPatternList = ["*"], countType = "imageCountMoreThan", countNumber = 20 }, action = { type = "expire" } }
  ] })
}

resource "aws_budgets_budget" "monthly" {
  name         = "vehub-monthly"
  budget_type  = "COST"
  limit_amount = "15"
  limit_unit   = "USD"
  time_unit    = "MONTHLY"
  dynamic "notification" {
    for_each = { actual5 = 5, actual10 = 10, actual15 = 15, forecast = 15 }
    content {
      comparison_operator        = "GREATER_THAN"
      threshold                  = notification.value
      threshold_type             = "ABSOLUTE_VALUE"
      notification_type          = notification.key == "forecast" ? "FORECASTED" : "ACTUAL"
      subscriber_email_addresses = [var.budget_email]
    }
  }
}
