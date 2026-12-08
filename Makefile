.PHONY: doctor init verify verify-db run run-mysql db-up db-stop smoke

doctor init verify verify-db run run-mysql db-up db-stop smoke:
	./scripts/harness.sh $@
