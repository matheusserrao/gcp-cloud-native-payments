output "service_urls" {
  value = { for role, service in google_cloud_run_v2_service.app : role => service.uri }
}

output "github_variables" {
  description = "Set these as repository variables in GitHub. None of them is secret."
  value = {
    GCP_PROJECT_ID   = var.project_id
    GCP_REGION       = var.region
    GCP_WIF_PROVIDER = google_iam_workload_identity_pool_provider.github.name
    GCP_DEPLOY_SA    = google_service_account.deploy.email
  }
}
