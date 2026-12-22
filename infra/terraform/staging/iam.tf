resource "aws_iam_openid_connect_provider" "vps" {
  count          = var.oidc_provider_enabled ? 1 : 0
  url            = local.issuer
  client_id_list = ["sts.amazonaws.com"]
}
locals {
  subjects = {
    vps-cert-manager = "cert-manager:cert-manager"
    vps-ecr-pull     = "vehub-stg:ecr-refresher"
  }
  grants = {
    vps-cert-manager = [
      {
        Effect   = "Allow"
        Action   = "route53:ChangeResourceRecordSets"
        Resource = data.aws_route53_zone.lab.arn
        # Every record in a batch must match. Reject absent context keys too.
        Condition = {
          "ForAllValues:StringEquals" = {
            "route53:ChangeResourceRecordSetsRecordTypes" = ["TXT"]
          }
          "ForAllValues:StringLike" = {
            "route53:ChangeResourceRecordSetsNormalizedRecordNames" = ["_acme-challenge.*"]
          }
          Null = {
            "route53:ChangeResourceRecordSetsRecordTypes"           = "false"
            "route53:ChangeResourceRecordSetsNormalizedRecordNames" = "false"
          }
        }
      },
      { Effect = "Allow", Action = "route53:ListResourceRecordSets", Resource = data.aws_route53_zone.lab.arn },
      { Effect = "Allow", Action = "route53:GetChange", Resource = "arn:aws:route53:::change/*" },
      { Effect = "Allow", Action = "route53:ListHostedZonesByName", Resource = "*" }
    ]
    vps-ecr-pull = [
      { Effect = "Allow", Action = "ecr:GetAuthorizationToken", Resource = "*" },
      { Effect = "Allow", Action = ["ecr:BatchGetImage", "ecr:GetDownloadUrlForLayer", "ecr:BatchCheckLayerAvailability"], Resource = [for repo in ["backend", "web", "checkin", "mock-payment"] : "arn:aws:ecr:ap-southeast-1:${local.account}:repository/vehub/${repo}"] }
    ]
  }
}
resource "aws_iam_role" "vps" {
  for_each             = var.oidc_provider_enabled ? local.subjects : {}
  name                 = each.key
  path                 = "/vehub/"
  permissions_boundary = "arn:aws:iam::${local.account}:policy/vehub/vehub-boundary"
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Federated = aws_iam_openid_connect_provider.vps[0].arn }
      Action    = "sts:AssumeRoleWithWebIdentity"
      Condition = { StringEquals = {
        "${local.host}:sub" = "system:serviceaccount:${each.value}"
        "${local.host}:aud" = "sts.amazonaws.com"
      } }
    }]
  })
}
resource "aws_iam_role_policy" "vps" {
  for_each = aws_iam_role.vps
  name     = each.key
  role     = each.value.name
  policy   = jsonencode({ Version = "2012-10-17", Statement = local.grants[each.key] })
}
output "role_arns" {
  value = { for name, role in aws_iam_role.vps : name => role.arn }
}
