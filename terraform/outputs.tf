
output "external_endpoint" {
  description = "The external IP and NodePort (used by backend for connection string)"
  value       = "${var.external_ip}:${try(kubernetes_service.db.spec[0].port[0].node_port, 0)}"
}

output "database_dns_endpoint" {
  description = "Internal DNS endpoint for the database service"
  value       = "${kubernetes_service.db.metadata[0].name}.${kubernetes_service.db.metadata[0].namespace}.svc.cluster.local:${kubernetes_service.db.spec[0].port[0].port}"
}

output "deployment_name" {
  description = "The name of the created Kubernetes Deployment"
  value       = kubernetes_deployment.db.metadata[0].name
}

output "pvc_name" {
  description = "The name of the PersistentVolumeClaim"
  value       = kubernetes_persistent_volume_claim.db_pvc.metadata[0].name
}

output "node_port" {
  description = "NodePort assigned to the DB service (when expose_external=true)"
  value       = try(kubernetes_service.db.spec[0].port[0].node_port, 0)
}
