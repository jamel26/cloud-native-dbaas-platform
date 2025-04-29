output "db_service_endpoint" {
  description = "Kubernetes service endpoint for the database"
  value       = "${kubernetes_service.db.metadata[0].name}.${kubernetes_service.db.metadata[0].namespace}.svc.cluster.local:${kubernetes_service.db.spec[0].port[0].port}"
}

output "external_endpoint" {
  description = "External endpoint for the database (if exposed)"
  value       = var.expose_external ? "192.168.204.153:${kubernetes_service.db.spec[0].port[0].node_port}" : null
}

output "pvc_name" {
  description = "Name of the persistent volume claim"
  value       = kubernetes_persistent_volume_claim.db_pvc.metadata[0].name
}

output "deployment_name" {
  description = "Name of the database deployment"
  value       = kubernetes_deployment.db.metadata[0].name
}