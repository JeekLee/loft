import { features } from "@/shared/config/features";
import { useIsMutating, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState, type CSSProperties } from "react";
import { useMyStudio, updateMyStudio, studioInfoQueryKey } from "@/entities/studio";
import { usePlaybackState } from "@/entities/playback";
import { useWorld, useWorldState, type WorldStudio } from "@/entities/world";
import { studioApi, type MyStudio } from "@/shared/api/studio";
import { studioPlaybackApi } from "@/shared/api/playback";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";
import { doorPlate, doorPreview } from "@/shared/ui/tokens";
import { Modal } from "@/shared/ui/modal";
import { Section, Confirm, LoadState, SaveState, errorKey, type ManagementError } from "./feedback";
import { DoorPreview } from "./DoorPreview";
import { PhotoEditor } from "./PhotoEditor";
import "./management.css";

export const plateVariables = Object.fromEntries([
  ...Object.entries(doorPlate).map(([key, value]) => [`--plate-${key}`, value]),
  ...Object.entries(doorPreview).map(([key, value]) => [`--door-${key}`, value]),
]) as CSSProperties;
export type ManagementTab = "basic" | "design" | "door" | "playlist" | "queue" | "regulars" | "kick" | "announcements";
export const managementTabGroups: { id: "studio" | "music" | "people" | "announcements"; tabs: ManagementTab[] }[] = [
  { id: "studio", tabs: ["basic", ...(features.studioDesigns ? ["design" as const] : []), "door"] },
  { id: "music", tabs: [...(features.studioPlaylist ? ["playlist" as const] : []), "queue"] },
  { id: "people", tabs: ["regulars", "kick"] },
  ...(features.studioNotices ? [{ id: "announcements" as const, tabs: ["announcements" as const] }] : []),
];
export const managementTabs = managementTabGroups.flatMap((group) => group.tabs);
const regularKey = ["studio", "me", "regulars"] as const;
export function DoorManagement({ studio }: { studio: WorldStudio }) {
  const mine = useMyStudio();
  const saved = mine.data?.studio;
  if (!saved) return <LoadState error={mine.isError} />;
  return (
    <div className="management-stack" style={plateVariables}>
      <PhotoEditor
        studioId={studio.studioId}
        version={saved.doorPhotoVersion}
        name={studio.name}
        color={saved.plateColor ?? defaultPlate(studio.slot)}
      />
      <DoorFields key={studio.studioId} studio={saved} name={studio.name} />
    </div>
  );
}
/** A field response is a snapshot: never let its unrelated fields replace newer cached values. */
function useSaveDoor(field: "plateColor" | "doorIntro") {
  const queryClient = useQueryClient();
  return (studio: MyStudio) => {
    updateMyStudio(queryClient, (state) =>
      state.studio?.id === studio.id
        ? { ...state, studio: { ...state.studio, [field]: studio[field] } }
        : state,
    );
    void queryClient.invalidateQueries({ queryKey: studioInfoQueryKey(studio.id) });
  };
}
function DoorFields({ studio, name }: { studio: MyStudio; name: string }) {
  const { t } = useTranslation();
  const savePlate = useSaveDoor("plateColor");
  const saveIntro = useSaveDoor("doorIntro");
  const queryClient = useQueryClient();
  const plateMutationKey = ["studio-door", studio.id, "plateColor"] as const;
  const introMutationKey = ["studio-door", studio.id, "doorIntro"] as const;
  // Mutation-cache guards survive leaving and reopening this tab.
  const platePending = useIsMutating({ mutationKey: plateMutationKey }) > 0;
  const introPending = useIsMutating({ mutationKey: introMutationKey }) > 0;
  // Ref guards close the interval before mutation notifications disable the DOM controls.
  const plateInFlight = useRef(false);
  const introInFlight = useRef(false);
  const [color, setColor] = useState(studio.plateColor ?? defaultPlate(studio.slot));
  const [intro, setIntro] = useState(studio.doorIntro);
  useEffect(() => {
    setColor(studio.plateColor ?? defaultPlate(studio.slot));
  }, [studio.plateColor, studio.slot]);
  useEffect(() => setIntro(studio.doorIntro), [studio.doorIntro]);
  const photoUrl = studio.doorPhotoVersion
    ? `/api/studios/${encodeURIComponent(studio.id)}/door-photo?v=${studio.doorPhotoVersion}`
    : undefined;
  const plate = useMutation({
    mutationKey: plateMutationKey,
    mutationFn: studioApi.setDoorPlate,
    onSuccess: savePlate,
    onSettled: () => {
      plateInFlight.current = false;
    },
  });
  const text = useMutation({
    mutationKey: introMutationKey,
    mutationFn: studioApi.setDoorIntro,
    onSuccess: saveIntro,
    onSettled: () => {
      introInFlight.current = false;
    },
  });
  const submitPlate = () => {
    if (plateInFlight.current || queryClient.isMutating({ mutationKey: plateMutationKey })) return;
    plateInFlight.current = true;
    plate.mutate(color === defaultPlate(studio.slot) ? null : color);
  };
  const submitIntro = () => {
    if (introInFlight.current || queryClient.isMutating({ mutationKey: introMutationKey })) return;
    introInFlight.current = true;
    text.mutate(
      intro
        .normalize("NFC")
        .replace(/[\r\n\v\f\u0085\u2028\u2029]+/gu, " ")
        .trim(),
    );
  };
  return (
    <>
      <Section title={t("management.plate.title")}>
        <p className="text-text-muted">
          {t("management.plate.hint", { color: t(`management.plate.${defaultPlate(studio.slot)}`) })}
        </p>
        <fieldset className="management-swatches" disabled={platePending}>
          <legend className="sr-only">{t("management.plate.title")}</legend>
          {plateColors.map((c) => (
            <label key={c} className="management-swatch" data-selected={color === c}>
              <input
                type="radio"
                name="door-plate"
                value={c}
                checked={color === c}
                disabled={platePending}
                onChange={() => {
                  if (plateInFlight.current || queryClient.isMutating({ mutationKey: plateMutationKey })) return;
                  setColor(c);
                  plate.reset();
                }}
              />
              <span className={`plate-chip plate-${c.toLowerCase()}`} aria-hidden="true" />
              <span>{t(`management.plate.${c}`)}</span>
              <small>
                {c === defaultPlate(studio.slot) ? t("management.plate.default") : ""}
                {color === c ? t("management.plate.selected") : ""}
              </small>
            </label>
          ))}
        </fieldset>
        <DoorPreview name={name} color={color} photo={photoUrl} />
        <button
          type="button"
          className={buttonClass("primary")}
          disabled={platePending}
          onClick={submitPlate}
        >
          {t("management.plate.save")}
        </button>
        <SaveState pending={platePending} error={plate.error} success={plate.isSuccess} />
      </Section>
      <Section title={t("management.intro.title")}>
        <p className="text-text-muted">{t("management.intro.hint")}</p>
        <label htmlFor="door-intro">{t("management.intro.label")}</label>
        <input
          id="door-intro"
          disabled={introPending}
          value={intro}
          aria-describedby="intro-counter"
          onChange={(e) => {
            if (introInFlight.current || queryClient.isMutating({ mutationKey: introMutationKey })) return;
            const value = e.target.value.normalize("NFC").replace(/[\r\n\v\f\u0085\u2028\u2029]/gu, " ");
            if ([...value].length <= 80) setIntro(value);
            text.reset();
          }}
        />
        <p id="intro-counter" className="text-text-muted">
          {t("management.intro.counter", { count: [...intro].length })}
        </p>
        <p className="management-pill">{intro || t("management.intro.emptyPreview")}</p>
        <button
          type="button"
          className={buttonClass("primary")}
          disabled={introPending}
          onClick={submitIntro}
        >
          {t("management.intro.save")}
        </button>
        <SaveState pending={introPending} error={text.error} success={text.isSuccess} />
      </Section>
    </>
  );
}
export const plateColors = ["VIOLET", "MINT", "AMBER", "PINK", "SKY", "ORANGE", "LEAF", "BONE"] as const;
export const defaultPlate = (slot: number) => plateColors[(slot - 1) % 4] ?? "VIOLET";
export function RegularsManagement() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const self = useWorldState((s) => s.selfUserId);
  const people = useWorldState((s) => s.people);
  const list = useQuery({
    queryKey: regularKey,
    queryFn: ({ signal }) => studioApi.regulars({ signal }),
    retry: false,
  });
  const [nickname, setNickname] = useState("");
  const [picker, setPicker] = useState(false);
  const [localError, setLocalError] = useState<ManagementError | null>(null);
  const [result, setResult] = useState("");
  const add = useMutation({
    mutationFn: studioApi.addRegular,
    onSuccess: (data) => {
      queryClient.setQueryData(regularKey, data);
      setNickname("");
      setPicker(false);
      setResult(t("management.regulars.added"));
    },
  });
  const remove = useMutation({
    mutationFn: studioApi.removeRegular,
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: regularKey });
      setResult(t("management.regulars.removed"));
    },
  });
  if (!list.data) return <LoadState error={list.isError} />;
  const { regulars, max } = list.data,
    full = regulars.length >= max,
    busy = add.isPending || remove.isPending;
  const inside = Object.values(people).filter(
    (p) => p.userId !== self && !regulars.some((r) => r.userId === p.userId),
  );
  const submit = () => {
    setLocalError(null);
    add.reset();
    setResult("");
    if (!/^.+#[0-9]{4}$/u.test(nickname.normalize("NFC").trim())) return setLocalError("format");
    if (regulars.some((r) => `${r.name}#${r.tag}` === nickname.normalize("NFC").trim()))
      return setLocalError("already");
    add.mutate({ nickname: nickname.normalize("NFC").trim() });
  };
  return (
    <div className="management-stack">
      <p className="text-text-muted">{t("management.regulars.hint")}</p>
      <Section title={t("management.regulars.addTitle")}>
        <form
          onSubmit={(e) => {
            e.preventDefault();
            submit();
          }}
          className="management-stack"
        >
          <label htmlFor="regular-nickname">{t("management.regulars.label")}</label>
          <input
            id="regular-nickname"
            value={nickname}
            disabled={full || busy}
            aria-describedby="regular-hint regular-error"
            onChange={(e) => {
              setNickname(e.target.value);
              setLocalError(null);
              add.reset();
            }}
          />
          <p id="regular-hint" className="text-text-muted">
            {t("management.regulars.exact")}
          </p>
          <div className="management-row">
            <button type="submit" className={buttonClass("primary")} disabled={full || busy}>
              {t("management.regulars.add")}
            </button>
            <button
              type="button"
              className={buttonClass("secondary")}
              disabled={full || busy}
              onClick={() => setPicker(true)}
            >
              {t("management.regulars.inside")}
            </button>
          </div>
          {full || localError || add.error ? (
            <p id="regular-error" role="alert" className="text-danger">
              {t(`management.error.${full ? "cap" : (localError ?? errorKey(add.error))}`)}
            </p>
          ) : (
            <span id="regular-error" />
          )}
          <p className="text-text-muted">{t("management.regulars.explanation")}</p>
        </form>
      </Section>
      <Section title={t("management.regulars.list")}>
        <p>{t("management.regulars.count", { count: regulars.length, max })}</p>
        {regulars.length === 0 ? (
          <p className="management-empty">{t("management.regulars.empty")}</p>
        ) : (
          <ul className="management-list">
            {regulars.map((r) => (
              <li key={r.userId}>
                <strong>{`${r.name}#${r.tag}`}</strong>
                <button
                  type="button"
                  className={buttonClass("secondary")}
                  disabled={busy}
                  onClick={() => {
                    setResult("");
                    setLocalError(null);
                    add.reset();
                    remove.mutate(r.userId);
                  }}
                >
                  {t("management.regulars.remove")}
                </button>
              </li>
            ))}
          </ul>
        )}
        <SaveState pending={busy} error={remove.error} success={false} />
        {result && <p role="status">{result}</p>}
      </Section>
      {picker && (
        <Modal title={t("management.regulars.inside")} onClose={() => setPicker(false)}>
          {inside.length === 0 ? (
            <p>{t("management.regulars.noPicker")}</p>
          ) : (
            <ul className="management-list">
              {inside.map((p) => (
                <li key={p.userId}>
                  <span>{`${p.name}#${p.tag}`}</span>
                  <button
                    type="button"
                    className={buttonClass("secondary")}
                    disabled={busy}
                    onClick={() => {
                      setLocalError(null);
                      add.mutate({ userId: p.userId });
                    }}
                  >
                    {t("management.regulars.add")}
                  </button>
                </li>
              ))}
            </ul>
          )}
          {add.error && (
            <p role="alert" className="text-danger">
              {t(`management.error.${errorKey(add.error)}`)}
            </p>
          )}
        </Modal>
      )}
    </div>
  );
}
export function KickManagement() {
  const { t } = useTranslation();
  const world = useWorld();
  const people = useWorldState((s) => s.people);
  const self = useWorldState((s) => s.selfUserId);
  const kick = useWorldState((s) => s.kick);
  const [target, setTarget] = useState("");
  const [minutes, setMinutes] = useState(0);
  const [confirm, setConfirm] = useState(false);
  const [sendError, setSendError] = useState(false);
  const inside = Object.values(people).filter((p) => p.userId !== self);
  const person = people[target];
  useEffect(() => {
    if (kick.status === "success") {
      setConfirm(false);
      setTarget("");
    }
  }, [kick]);
  const busy = kick.status === "pending",
    error = sendError
      ? t("management.kick.error")
      : kick.status === "error"
        ? t(kick.code === "STU-027" ? "management.kick.rate" : "management.kick.error")
        : undefined;
  return (
    <div className="management-stack">
      <p className="text-text-muted">{t("management.kick.hint")}</p>
      <Section title={t("management.kick.people")}>
        <p className="text-text-muted">{t("management.kick.pickHint")}</p>
        {inside.length === 0 ? (
          <p className="management-empty">{t("management.kick.empty")}</p>
        ) : (
          <ul className="management-list">
            {inside.map((p) => (
              <li key={p.userId}>
                <label className="management-kick-person">
                  <input
                    type="radio"
                    name="kick-user"
                    aria-label={`${p.name}#${p.tag}`}
                    checked={target === p.userId}
                    onChange={() => setTarget(p.userId)}
                    disabled={busy}
                  />
                  <span>
                    {p.name}
                    <span className="management-person-tag">{`#${p.tag}`}</span>
                  </span>
                </label>
              </li>
            ))}
          </ul>
        )}
      </Section>
      <Section title={t("management.kick.action")}>
        <label htmlFor="kick-duration">{t("management.kick.when")}</label>
        <select
          id="kick-duration"
          value={minutes}
          onChange={(event) => setMinutes(Number(event.target.value))}
          disabled={busy}
        >
          {[0, 10, 30, 60].map((n) => (
            <option key={n} value={n}>
              {t(n ? "management.kick.after" : "management.kick.now", { minutes: n })}
            </option>
          ))}
        </select>
        <p className="text-text-muted">{t("management.kick.explanation")}</p>
        <button
          type="button"
          className={buttonClass("dangerSolid")}
          disabled={!person || target === self || busy}
          onClick={() => {
            setSendError(false);
            setConfirm(true);
          }}
        >
          {t("management.kick.continue")}
        </button>
        {kick.status === "success" && <p role="status">{t("management.kick.done")}</p>}
        {error && !confirm && (
          <p role="alert" className="text-danger">
            {error}
          </p>
        )}
      </Section>
      {confirm && (
        <Confirm
          title={t("management.kick.confirmPersonTitle", { name: person?.name ?? t("management.kick.left") })}
          body={
            <>
              <p>{t("management.kick.confirmMove")}</p>
              <p>
                {t(minutes ? "management.kick.confirmBanPeriod" : "management.kick.confirmOpen", { minutes })}
              </p>
            </>
          }
          busy={busy}
          error={!person ? t("management.kick.error") : error}
          onCancel={() => setConfirm(false)}
          onConfirm={() => {
            if (person) setSendError(!world.kickFromStudio(target, minutes));
          }}
          action={t("management.kick.immediate")}
        />
      )}
    </div>
  );
}
export function QueueManagement({ studioId }: { studioId: string }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const live = usePlaybackState((s) =>
    s.channelId === `studio:${studioId}` ? s.state?.queuePolicy : undefined,
  );
  const state = useQuery({
    queryKey: ["studios", studioId, "playback"],
    queryFn: ({ signal }) => studioPlaybackApi.state(studioId, { signal }),
    retry: false,
  });
  const [draft, setDraft] = useState<"ANYONE" | "OWNER_AND_REGULARS" | null>(null);
  const policy = live ?? state.data?.queuePolicy ?? "ANYONE";
  useEffect(() => setDraft(null), [policy, studioId]);
  const mutation = useMutation({
    mutationFn: (next: "ANYONE" | "OWNER_AND_REGULARS") => studioPlaybackApi.setQueuePolicy(studioId, next),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ["studios", studioId, "playback"] });
      setDraft(null);
    },
    onError: () => setDraft(null),
  });
  if (!state.data && !live) return <LoadState error={state.isError} />;
  const selected = draft ?? policy;
  return (
    <div className="management-stack">
      <p className="text-text-muted">{t("management.queue.hint")}</p>
      <Section>
        <fieldset className="management-segment">
          <legend className="sr-only">{t("management.queue.title")}</legend>
          {(["ANYONE", "OWNER_AND_REGULARS"] as const).map((value) => (
            <label key={value} data-selected={selected === value}>
              <input
                type="radio"
                name="queue-policy"
                checked={selected === value}
                disabled={mutation.isPending}
                onChange={() => {
                  setDraft(value);
                  mutation.reset();
                }}
              />
              {t(`management.queue.${value}`)}
            </label>
          ))}
        </fieldset>
        <strong>{t("management.queue.ANYONE")}</strong>
        <p className="text-text-muted">{t("management.queue.descriptionANYONE")}</p>
        <strong>{t("management.queue.OWNER_AND_REGULARS")}</strong>
        <p className="text-text-muted">{t("management.queue.descriptionOWNER_AND_REGULARS")}</p>
        <p className="management-banner">{t("management.queue.own")}</p>
        <button
          type="button"
          className={buttonClass("primary")}
          disabled={mutation.isPending}
          onClick={() => mutation.mutate(selected)}
        >
          {t("management.queue.save")}
        </button>
        <SaveState pending={mutation.isPending} error={mutation.error} success={mutation.isSuccess} />
      </Section>
    </div>
  );
}

export function StudioDoorInfo(
  studio: Pick<MyStudio, "id" | "name" | "slot" | "plateColor" | "doorPhotoVersion" | "doorIntro">,
) {
  const { t } = useTranslation();
  const color = studio.plateColor ?? defaultPlate(studio.slot);
  const photo = studio.doorPhotoVersion
    ? `/api/studios/${encodeURIComponent(studio.id)}/door-photo?v=${studio.doorPhotoVersion}`
    : undefined;
  return (
    <>
      <div className="management-info-preview">
        <DoorPreview name={studio.name} color={color} photo={photo} caption="" />
        <div>
          {photo ? (
            <img className="management-photo" src={photo} alt={t("management.photo.currentAlt")} />
          ) : (
            <p>{t("management.photo.empty")}</p>
          )}
          <p className="management-row">
            <span className={`plate-chip plate-${color.toLowerCase()}`} aria-hidden="true" />
            {t(`management.plate.${color}`)}
            {t("management.info.plateSuffix")}
          </p>
        </div>
      </div>
      <p>{studio.doorIntro || t("management.info.noIntro")}</p>
    </>
  );
}
