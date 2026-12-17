resource "google_service_account" "runtime" {
  for_each     = toset(["api", "worker"])
  account_id   = "payment-${each.key}"
  display_name = "Payment Lab ${each.key} runtime"
  depends_on   = [google_project_service.apis]
}

# Firestore IAM is per database at best, so both roles share data access.
resource "google_project_iam_member" "firestore" {
  for_each = google_service_account.runtime
  project  = var.project_id
  role     = "roles/datastore.user"
  member   = each.value.member
}

# Both services are private: there is no allUsers invoker binding anywhere.
resource "google_cloud_run_v2_service" "app" {
  for_each            = google_service_account.runtime
  name                = "payment-${each.key}"
  location            = var.region
  deletion_protection = false

  scaling {
    min_instance_count = 0
    max_instance_count = 1
  }

  template {
    service_account                  = each.value.email
    timeout                          = "45s"
    max_instance_request_concurrency = 10

    scaling {
      min_instance_count = 0
      max_instance_count = 1
    }

    containers {
      image = local.bootstrap_image
      ports {
        container_port = 8080
      }
      resources {
        limits            = { cpu = "1", memory = "512Mi" }
        cpu_idle          = true # billed only while handling requests
        startup_cpu_boost = true
      }
      env {
        name  = "APP_ROLE"
        value = each.key
      }
      env {
        name  = "GCP_PROJECT_ID"
        value = var.project_id
      }
      env {
        name  = "PUBSUB_TOPIC"
        value = google_pubsub_topic.requested.name
      }
    }
  }

  lifecycle {
    ignore_changes = [template[0].containers[0].image, client, client_version]
  }
  depends_on = [google_project_iam_member.firestore]
}
