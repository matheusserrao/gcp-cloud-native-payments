resource "google_monitoring_notification_channel" "email" {
  display_name = "Payment Lab owner"
  type         = "email"
  labels       = { email_address = var.alert_email }
}

# A dead letter means a payment is stuck in PENDING, so even one is worth an email.
resource "google_monitoring_alert_policy" "dead_letters" {
  display_name          = "Payment Lab: event in the dead-letter topic"
  combiner              = "OR"
  notification_channels = [google_monitoring_notification_channel.email.name]

  conditions {
    display_name = "Undelivered dead letters above 0"
    condition_threshold {
      filter = join(" AND ", [
        "resource.type = \"pubsub_subscription\"",
        "resource.labels.subscription_id = \"${google_pubsub_subscription.inspection.name}\"",
        "metric.type = \"pubsub.googleapis.com/subscription/num_undelivered_messages\"",
      ])
      comparison      = "COMPARISON_GT"
      threshold_value = 0
      duration        = "0s"
      aggregations {
        alignment_period   = "60s"
        per_series_aligner = "ALIGN_MAX"
      }
    }
  }

  documentation {
    mime_type = "text/markdown"
    content   = "An event failed every delivery attempt. Pull it from `${google_pubsub_subscription.inspection.name}`, check the worker logs, then publish it again to `${google_pubsub_topic.requested.name}`. Replaying is safe: the worker ignores events it already processed."
  }
}

locals {
  run_filter = "resource.type = \"cloud_run_revision\" AND resource.labels.service_name = monitoring.regex.full_match(\"payment-(api|worker)\")"
  sub_filter = "resource.type = \"pubsub_subscription\" AND resource.labels.subscription_id"

  charts = [
    {
      title   = "Requests by service and status"
      filter  = "${local.run_filter} AND metric.type = \"run.googleapis.com/request_count\""
      aligner = "ALIGN_RATE", reducer = "REDUCE_SUM"
      groups  = ["resource.label.service_name", "metric.label.response_code_class"]
    },
    {
      title   = "Latency, 95th percentile (ms)"
      filter  = "${local.run_filter} AND metric.type = \"run.googleapis.com/request_latencies\""
      aligner = "ALIGN_PERCENTILE_95", reducer = "REDUCE_MAX"
      groups  = ["resource.label.service_name"]
    },
    {
      title   = "Oldest event waiting for the worker (s)"
      filter  = "${local.sub_filter} = \"${google_pubsub_subscription.processor.name}\" AND metric.type = \"pubsub.googleapis.com/subscription/oldest_unacked_message_age\""
      aligner = "ALIGN_MAX", reducer = "REDUCE_MAX"
      groups  = []
    },
    {
      title   = "Dead letters"
      filter  = "${local.sub_filter} = \"${google_pubsub_subscription.inspection.name}\" AND metric.type = \"pubsub.googleapis.com/subscription/num_undelivered_messages\""
      aligner = "ALIGN_MAX", reducer = "REDUCE_MAX"
      groups  = []
    },
  ]
}

resource "google_monitoring_dashboard" "payments" {
  dashboard_json = jsonencode({
    displayName = "Payment Lab"
    gridLayout = {
      columns = "2"
      widgets = [for c in local.charts : {
        title = c.title
        xyChart = {
          dataSets = [{
            plotType   = "LINE"
            targetAxis = "Y1"
            timeSeriesQuery = {
              timeSeriesFilter = {
                filter = c.filter
                # The API drops empty lists, so leave groupByFields out when unused.
                aggregation = merge({
                  alignmentPeriod    = "60s"
                  perSeriesAligner   = c.aligner
                  crossSeriesReducer = c.reducer
                }, length(c.groups) > 0 ? { groupByFields = c.groups } : {})
              }
            }
          }]
        }
      }]
    }
  })
}
