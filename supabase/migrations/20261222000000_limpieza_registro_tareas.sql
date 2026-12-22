-- El registro de tareas programadas crecía unos 4 MB al día y no se borraba nunca. Se guarda solo la última semana.
delete from cron.job_run_details where start_time < now() - interval '7 days';
select cron.schedule('ivaruta-limpia-registro', '23 3 * * *', $$delete from cron.job_run_details where start_time < now() - interval '7 days'$$);
