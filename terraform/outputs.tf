output "db_service_endpoint" {
  description = "The internal service endpoint for the database"
  value       = "${kubernetes_service.db.metadata[0].name}.${kubernetes_service.db.metadata[0].namespace}.svc.cluster.local:${kubernetes_service.db.spec[0].port[0].port}"
}

output "external_endpoint" {
  description = "The external endpoint if expose_external is true"
  value       = var.expose_external ? "192.168.204.153:${kubernetes_service.db.spec[0].port[0].node_port}" : null
}

output "pvc_name" {
  description = "The name of the persistent volume claim"
  value       = kubernetes_persistent_volume_claim.db_pvc.metadata[0].name
}

output "deployment_name" {
  description = "The name of the deployment"
  value       = kubernetes_deployment.db.metadata[0].name
}