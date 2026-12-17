variable "project_id" {
  description = "Dedicated Google Cloud project."
  type        = string
}

variable "region" {
  description = "Region for every resource. The Firestore location cannot be changed later."
  type        = string
  default     = "us-central1"
}

variable "github_repository_id" {
  description = "Numeric GitHub repository ID. Unlike a name, it cannot be taken over after a rename."
  type        = string
  default     = "1499944867"
}

variable "github_owner_id" {
  description = "Numeric GitHub owner ID."
  type        = string
  default     = "12735151"
}

variable "alert_email" {
  description = "Receives alerts. Set it in terraform.tfvars, which Git ignores."
  type        = string
}
