resource "google_pubsub_topic" "requested" {
  name       = "payment-requested-v1"
  depends_on = [google_project_service.apis]
}

resource "google_pubsub_topic" "dead_letter" {
  name       = "payment-requested-dlq-v1"
  depends_on = [google_project_service.apis]
}

resource "google_pubsub_subscription" "inspection" {
  name                       = "payment-dlq-inspection-v1"
  topic                      = google_pubsub_topic.dead_letter.id
  message_retention_duration = "604800s"
}

resource "google_service_account" "push" {
  account_id   = "payment-push"
  display_name = "Pub/Sub push identity"
  depends_on   = [google_project_service.apis]
}

resource "google_pubsub_subscription" "processor" {
  name                 = "payment-processor-v1"
  topic                = google_pubsub_topic.requested.id
  ack_deadline_seconds = 60 # longer than the worker timeout, so a JVM cold start is not a failed attempt

  push_config {
    push_endpoint = "${google_cloud_run_v2_service.app["worker"].uri}/internal/pubsub/payment-requested"
    oidc_token {
      service_account_email = google_service_account.push.email
      audience              = google_cloud_run_v2_service.app["worker"].uri
    }
  }
  retry_policy {
    minimum_backoff = "5s"
    maximum_backoff = "60s"
  }
  dead_letter_policy {
    dead_letter_topic     = google_pubsub_topic.dead_letter.id
    max_delivery_attempts = 5 # approximate by design
  }
  expiration_policy {
    ttl = "" # never expire
  }
  depends_on = [
    google_cloud_run_v2_service_iam_member.push_invokes_worker,
    google_service_account_iam_member.pubsub_mints_push_token,
    google_pubsub_topic_iam_member.agent_publishes_dead_letters,
  ]
}

resource "google_pubsub_topic_iam_member" "api_publishes" {
  topic  = google_pubsub_topic.requested.name
  role   = "roles/pubsub.publisher"
  member = google_service_account.runtime["api"].member
}

resource "google_cloud_run_v2_service_iam_member" "push_invokes_worker" {
  name     = google_cloud_run_v2_service.app["worker"].name
  location = var.region
  role     = "roles/run.invoker"
  member   = google_service_account.push.member
}

# Google's Pub/Sub service agent signs the push token and moves dead letters.
resource "google_service_account_iam_member" "pubsub_mints_push_token" {
  service_account_id = google_service_account.push.name
  role               = "roles/iam.serviceAccountTokenCreator"
  member             = local.pubsub_agent
  depends_on         = [google_pubsub_topic.requested] # the agent exists once Pub/Sub is in use
}

resource "google_pubsub_topic_iam_member" "agent_publishes_dead_letters" {
  topic  = google_pubsub_topic.dead_letter.name
  role   = "roles/pubsub.publisher"
  member = local.pubsub_agent
}

resource "google_pubsub_subscription_iam_member" "agent_acks_source" {
  subscription = google_pubsub_subscription.processor.name
  role         = "roles/pubsub.subscriber"
  member       = local.pubsub_agent
}
