from django.urls import path

from .views import (AvailabilityView, GpuLeaseView, GpuQueueSummaryView,
                    GpuQuotaView, RuntimeInstanceView, WorkerDetailView,
                    WorkerHeartbeatView, WorkerListView)

urlpatterns = [
    path("runtime/instances", RuntimeInstanceView.as_view()),
    path("runtime/gpu/leases", GpuLeaseView.as_view()),
    path("runtime/gpu/queues/summary", GpuQueueSummaryView.as_view()),
    path("runtime/gpu/quotas/<str:tenant_id>", GpuQuotaView.as_view()),
    path("runtime/availability", AvailabilityView.as_view()),
    path("runtime/workers", WorkerListView.as_view()),
    path("runtime/workers/<str:worker_subject>", WorkerDetailView.as_view()),
    path("internal/worker/heartbeat", WorkerHeartbeatView.as_view()),
]
