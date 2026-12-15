resource "random_id" "state" {
  byte_length = 8
}

locals {
  buckets   = var.create_trail ? toset(["state", "trail"]) : toset(["state"])
  trail_arn = "arn:aws:cloudtrail:ap-southeast-1:${local.account}:trail/vehub-management"
}

resource "aws_s3_bucket" "private" {
  for_each = local.buckets
  bucket   = each.key == "state" ? "vehub-tfstate-${random_id.state.hex}" : "vehub-trail-${local.account}-ap-southeast-1"
}
resource "aws_s3_bucket_public_access_block" "private" {
  for_each                = aws_s3_bucket.private
  bucket                  = each.value.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}
resource "aws_s3_bucket_ownership_controls" "private" {
  for_each = aws_s3_bucket.private
  bucket   = each.value.id
  rule {
    object_ownership = "BucketOwnerEnforced"
  }
}
resource "aws_s3_bucket_server_side_encryption_configuration" "private" {
  for_each = aws_s3_bucket.private
  bucket   = each.value.id
  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}
resource "aws_s3_bucket_versioning" "state" {
  bucket = aws_s3_bucket.private["state"].id
  versioning_configuration {
    status = "Enabled"
  }
}
resource "aws_s3_bucket_lifecycle_configuration" "private" {
  for_each   = aws_s3_bucket.private
  bucket     = each.value.id
  depends_on = [aws_s3_bucket_versioning.state]
  rule {
    id     = "retention"
    status = "Enabled"
    filter {}
    abort_incomplete_multipart_upload {
      days_after_initiation = 7
    }
    dynamic "noncurrent_version_expiration" {
      for_each = each.key == "state" ? [1] : []
      content {
        noncurrent_days = 30
      }
    }
    dynamic "expiration" {
      for_each = each.key == "trail" ? [1] : []
      content {
        days = 90
      }
    }
  }
}
resource "aws_s3_bucket_policy" "private" {
  for_each   = aws_s3_bucket.private
  bucket     = each.value.id
  depends_on = [aws_s3_bucket_public_access_block.private]
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = concat([{
      Effect    = "Deny"
      Principal = "*"
      Action    = "s3:*"
      Resource  = [each.value.arn, "${each.value.arn}/*"]
      Condition = { Bool = { "aws:SecureTransport" = "false" } }
      }], each.key == "trail" ? [
      {
        Effect    = "Allow"
        Principal = { Service = "cloudtrail.amazonaws.com" }
        Action    = "s3:GetBucketAcl"
        Resource  = each.value.arn
        Condition = { StringEquals = { "aws:SourceArn" = local.trail_arn } }
      },
      {
        Effect    = "Allow"
        Principal = { Service = "cloudtrail.amazonaws.com" }
        Action    = "s3:PutObject"
        Resource  = "${each.value.arn}/AWSLogs/${local.account}/*"
        Condition = { StringEquals = { "aws:SourceArn" = local.trail_arn, "s3:x-amz-acl" = "bucket-owner-full-control" } }
      }
    ] : [])
  })
}
resource "aws_cloudtrail" "management" {
  count                         = var.create_trail ? 1 : 0
  name                          = "vehub-management"
  s3_bucket_name                = aws_s3_bucket.private["trail"].id
  is_multi_region_trail         = true
  include_global_service_events = true
  enable_log_file_validation    = true
  event_selector {
    read_write_type           = "All"
    include_management_events = true
  }
  depends_on = [aws_s3_bucket_policy.private]
}
