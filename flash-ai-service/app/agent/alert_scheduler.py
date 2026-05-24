from apscheduler.schedulers.asyncio import AsyncIOScheduler

from app.agent.inventory_alert import run_inventory_alert
from app.core.config import settings

"""
调度警告任务
"""

scheduler = AsyncIOScheduler()


def start_alert_scheduler() -> None:
    scheduler.add_job(
        run_inventory_alert,
        trigger="interval",
        minutes=settings.alert_schedule_minutes,
        id="inventory_alert",
        replace_existing=True,
    )
    scheduler.start()
