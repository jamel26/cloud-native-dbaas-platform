variable "external_ip" {
  description = "External IP used for NodePort access"
  type        = string
  default     = "192.168.204.153"
}

output "database_dns_endpoint" {
  description = "Internal service DNS endpoint"
  value       = join(":", [
    "${kubernetes_service.db.metadata[0].name}.${kubernetes_service.db.metadata[0].namespace}.svc.cluster.local",
    kubernetes_service.db.spec[0].port[0].port
  ])
}


#output "database_nodeport_endpoint" {
 # description = "The external NodePort endpoint"
  #value = var.expose_external && try(kubernetes_service.db.spec[0].port[0].node_port, 0) > 0 ?
  #format("%s:%s", var.external_ip, kubernetes_service.db.spec[0].port[0].node_port) :
  #"Not exposed externally"
#}



output "deployment_name" {
  description = "The name of the Kubernetes deployment"
  value       = kubernetes_deployment.db.metadata[0].name
}

output "pvc_name" {
  description = "The name of the persistent volume claim"
  value       = kubernetes_persistent_volume_claim.db_pvc.metadata[0].name
}
