locals {
  github = "token.actions.githubusercontent.com"
  main   = "${var.github_sub_prefix}:ref:refs/heads/main"
  subjects = {
    gha-ecr-push = [local.main]
    gha-tf-plan  = ["${var.github_sub_prefix}:pull_request", local.main]
    gha-tf-apply = ["${var.github_sub_prefix}:environment:production"]
  }
  roles     = "arn:aws:iam::${local.account}:role/vehub/*"
  policies  = "arn:aws:iam::${local.account}:policy/vehub/*"
  boundary  = "arn:aws:iam::${local.account}:policy/vehub/vehub-boundary"
  protected = [local.boundary, "arn:aws:iam::${local.account}:role/vehub/gha-*"]
  # CloudFront certificates, edge WAF and monitoring need us-east-1.
  # Keep global APIs available while denying regional workloads there.
  east_guard = {
    Effect    = "Deny"
    NotAction = ["acm:*", "cloudfront:*", "wafv2:*", "route53:*", "iam:*", "sts:*", "budgets:*", "ce:*", "cloudwatch:*"]
    Resource  = "*"
    Condition = { StringEquals = { "aws:RequestedRegion" = "us-east-1" } }
  }
  region_guard = {
    Effect    = "Deny"
    NotAction = ["iam:*", "route53:*", "cloudfront:*", "budgets:*", "ce:*", "organizations:*", "support:*", "sts:*", "pricing:*", "waf:*"]
    Resource  = "*"
    Condition = { StringNotEquals = { "aws:RequestedRegion" = ["ap-southeast-1", "us-east-1"] } }
  }
}

resource "aws_iam_openid_connect_provider" "github" {
  url            = "https://${local.github}"
  client_id_list = ["sts.amazonaws.com"]
}

resource "aws_iam_role" "gha" {
  for_each = local.subjects
  name     = each.key
  path     = "/vehub/"
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Federated = aws_iam_openid_connect_provider.github.arn }
      Action    = "sts:AssumeRoleWithWebIdentity"
      Condition = { StringEquals = {
        "${local.github}:aud" = "sts.amazonaws.com"
        "${local.github}:sub" = each.value
      } }
    }]
  })
}

resource "aws_iam_role_policy" "push" {
  role = aws_iam_role.gha["gha-ecr-push"].name
  name = "vehub-images"
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = "ecr:GetAuthorizationToken", Resource = "*" },
      {
        Effect   = "Allow"
        Action   = ["ecr:BatchCheckLayerAvailability", "ecr:DescribeImages", "ecr:BatchGetImage", "ecr:GetDownloadUrlForLayer", "ecr:InitiateLayerUpload", "ecr:UploadLayerPart", "ecr:CompleteLayerUpload", "ecr:PutImage"]
        Resource = [for repo in aws_ecr_repository.app : repo.arn]
      }
    ]
  })
}

resource "aws_iam_role_policy_attachment" "managed" {
  for_each   = { gha-tf-plan = "ReadOnlyAccess", gha-tf-apply = "PowerUserAccess" }
  role       = aws_iam_role.gha[each.key].name
  policy_arn = "arn:aws:iam::aws:policy/${each.value}"
}
resource "aws_iam_role_policy" "plan" {
  role = aws_iam_role.gha["gha-tf-plan"].name
  name = "vehub-state-read"
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = "s3:ListBucket", Resource = aws_s3_bucket.private["state"].arn },
      { Effect = "Allow", Action = "s3:GetObject", Resource = "${aws_s3_bucket.private["state"].arn}/*" }
    ]
  })
}
resource "aws_iam_policy" "boundary" {
  # Ceiling only. Each workload still needs a least-privilege identity policy.
  #checkov:skip=CKV_AWS_286:No IAM delegation in this ceiling. CI cannot attach it as a grant.
  #checkov:skip=CKV_AWS_287:Secret APIs are in scope for D5-D9. Workload grants must name the secret.
  #checkov:skip=CKV_AWS_288:Project data services span stacks. State bucket is explicitly denied.
  #checkov:skip=CKV_AWS_289:Resource policy APIs require a separate workload grant and review.
  #checkov:skip=CKV_AWS_290:Service writes are bounded by each role's own grants and the region deny.
  #checkov:skip=CKV_AWS_355:Future stack ARNs are unknown here. Scope them in role policies.
  name = "vehub-boundary"
  path = "/vehub/"
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect = "Allow"
        Action = [
          "ec2:*", "elasticloadbalancing:*", "autoscaling:*", "eks:*", "eks-auth:*", "ecs:*", "ecr:*", "application-autoscaling:*",
          "rds:*", "elasticache:*", "s3:*", "sqs:*", "sns:*", "ses:*", "ssm:*", "ssmmessages:*", "secretsmanager:*", "kms:*",
          "cloudfront:*", "acm:*", "wafv2:*", "cloudwatch:*", "logs:*", "xray:*", "prometheus:*", "grafana:*", "events:*",
          "lambda:*", "backup:*", "guardduty:*", "config:*", "cloudtrail:*", "sts:GetCallerIdentity", "route53:List*", "route53:Get*"
        ]
        Resource = "*"
      },
      { Effect = "Allow", Action = "route53:ChangeResourceRecordSets", Resource = aws_route53_zone.lab.arn },
      { Effect = "Deny", Action = ["iam:*User*", "iam:*AccessKey*"], Resource = "*" },
      { Effect = "Deny", Action = "s3:*", Resource = [aws_s3_bucket.private["state"].arn, "${aws_s3_bucket.private["state"].arn}/*"] },
      local.east_guard,
      local.region_guard
    ]
  })
}

resource "aws_iam_role_policy" "apply" {
  role = aws_iam_role.gha["gha-tf-apply"].name
  name = "vehub-bounded-iam"
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      local.east_guard,
      local.region_guard,
      {
        Effect    = "Deny"
        Action    = "iam:AttachRolePolicy"
        Resource  = "*"
        Condition = { ArnEquals = { "iam:PolicyARN" = local.boundary } }
      },
      { Effect = "Deny", Action = "iam:*", Resource = local.protected },
      { Effect = "Deny", Action = ["iam:DeleteRolePermissionsBoundary", "iam:DeleteServiceLinkedRole"], Resource = "*" },
      {
        Effect   = "Deny"
        Action   = "iam:CreateServiceLinkedRole"
        Resource = "*"
        Condition = {
          StringNotEquals = {
            "iam:AWSServiceName" = [
              "ecs.amazonaws.com", "elasticloadbalancing.amazonaws.com", "autoscaling.amazonaws.com",
              "rds.amazonaws.com", "elasticache.amazonaws.com", "eks.amazonaws.com", "eks-nodegroup.amazonaws.com"
            ]
          }
        }
      },
      { Effect = "Deny", Action = ["route53:ChangeResourceRecordSets", "route53:DeleteHostedZone", "route53:CreateHostedZone"], NotResource = aws_route53_zone.lab.arn },
      { Effect = "Deny", Action = "route53:DeleteHostedZone", Resource = "*" },
      {
        Effect    = "Allow"
        Action    = ["iam:CreateRole", "iam:PutRolePermissionsBoundary"]
        Resource  = local.roles
        Condition = { ArnEquals = { "iam:PermissionsBoundary" = aws_iam_policy.boundary.arn } }
      },
      {
        Effect   = "Allow"
        Action   = ["iam:CreateInstanceProfile", "iam:DeleteInstanceProfile", "iam:GetInstanceProfile", "iam:TagInstanceProfile", "iam:UntagInstanceProfile", "iam:AddRoleToInstanceProfile", "iam:RemoveRoleFromInstanceProfile"]
        Resource = "arn:aws:iam::${local.account}:instance-profile/vehub/*"
      },
      {
        Effect   = "Allow"
        Action   = ["iam:UpdateRole", "iam:UpdateAssumeRolePolicy", "iam:TagRole", "iam:UntagRole", "iam:DeleteRole"]
        Resource = local.roles
      },
      {
        Effect    = "Allow"
        Action    = ["iam:PutRolePolicy", "iam:DeleteRolePolicy", "iam:AttachRolePolicy", "iam:DetachRolePolicy"]
        Resource  = local.roles
        Condition = { ArnEquals = { "iam:PermissionsBoundary" = aws_iam_policy.boundary.arn } }
      },
      {
        Effect   = "Allow"
        Action   = ["iam:GetRole", "iam:GetRolePolicy", "iam:ListRolePolicies", "iam:ListAttachedRolePolicies", "iam:ListInstanceProfilesForRole", "iam:PassRole"]
        Resource = local.roles
      },
      {
        Effect   = "Allow"
        Action   = ["iam:CreatePolicy", "iam:DeletePolicy", "iam:CreatePolicyVersion", "iam:DeletePolicyVersion", "iam:SetDefaultPolicyVersion", "iam:TagPolicy", "iam:UntagPolicy", "iam:GetPolicy", "iam:GetPolicyVersion", "iam:ListPolicyVersions", "iam:ListEntitiesForPolicy"]
        Resource = local.policies
      }
    ]
  })
}
