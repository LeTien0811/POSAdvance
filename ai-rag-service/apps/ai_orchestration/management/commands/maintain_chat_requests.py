"""Cloud maintenance; use a supervised process, never depend on the laptop."""
import time

from django.core.management.base import BaseCommand
from django.db import close_old_connections

from apps.ai_orchestration.services import maintain_chat_requests


class Command(BaseCommand):
    help = "Settle expired CHAT requests and recover stale leases."

    def add_arguments(self, parser):
        parser.add_argument("--loop", action="store_true")

    def handle(self, *args, **options):
        while True:
            close_old_connections()
            while maintain_chat_requests() >= 100:
                pass
            if not options["loop"]:
                return
            time.sleep(5)
