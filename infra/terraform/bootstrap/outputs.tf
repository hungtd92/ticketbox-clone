output "state_bucket" {
  value = aws_s3_bucket.private["state"].id
}
output "role_arns" {
  value = { for key, role in aws_iam_role.gha : key => role.arn }
}
output "ecr_urls" {
  value = { for key, repo in aws_ecr_repository.app : key => repo.repository_url }
}
output "name_servers" {
  value = aws_route53_zone.lab.name_servers
}
