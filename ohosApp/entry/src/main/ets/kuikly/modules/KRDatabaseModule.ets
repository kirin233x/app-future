import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { relationalStore } from '@kit.ArkData';
import { BusinessError } from '@kit.BasicServicesKit';
import { AppGlobal } from '../AppGlobal';
import { fail, ModuleSupport } from './ModuleSupport';

interface Statement {
  sql: string;
  args?: relationalStore.ValueType[];
}

interface DatabaseArgs {
  db?: string;
  sql?: string;
  args?: relationalStore.ValueType[];
  statements?: Statement[];
}

interface DatabaseResult {
  ok: boolean;
  rows?: relationalStore.ValuesBucket[];
}

/** 数据库 Module（relationalStore，异步单次）。协议见 docs/modules/bridge.md。所有操作排成一队，按到达顺序执行，事务不会互相穿插 */
export class KRDatabaseModule extends KuiklyRenderBaseModule {
  static readonly MODULE_NAME = 'KRDatabaseModule';
  private static stores: Map<string, relationalStore.RdbStore> = new Map();
  private static tail: Promise<void> = Promise.resolve();

  syncMode(): boolean {
    return false;
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    if (method !== 'query' && method !== 'batch') {
      return null;
    }
    const a = ModuleSupport.parse<DatabaseArgs>(params);
    KRDatabaseModule.tail = KRDatabaseModule.tail.then(async () => {
      try {
        const store = await KRDatabaseModule.open(a.db ?? '');
        const r: DatabaseResult = method === 'query' ? await KRDatabaseModule.query(store, a) : await KRDatabaseModule.batch(store, a.statements ?? []);
        ModuleSupport.reply(callback, r);
      } catch (e) {
        ModuleSupport.reply(callback, fail('sql', `${(e as BusinessError).code} ${(e as BusinessError).message}`));
      }
    });
    return null;
  }

  private static async open(name: string): Promise<relationalStore.RdbStore> {
    const cached = KRDatabaseModule.stores.get(name);
    if (cached) {
      return cached;
    }
    const ctx = AppGlobal.context;
    if (!ctx || !/^[A-Za-z0-9_-]+$/.test(name)) {
      throw new Error('invalid database');
    }
    const config: relationalStore.StoreConfig = { name: `${name}.db`, securityLevel: relationalStore.SecurityLevel.S2 };
    // 应用级目录：换 Ability 也是同一个库
    const store = await relationalStore.getRdbStore(ctx.getApplicationContext(), config);
    KRDatabaseModule.stores.set(name, store);
    return store;
  }

  private static async query(store: relationalStore.RdbStore, a: DatabaseArgs): Promise<DatabaseResult> {
    const set = await store.querySql(a.sql ?? '', a.args ?? []);
    try {
      const rows: relationalStore.ValuesBucket[] = [];
      while (set.goToNextRow()) {
        rows.push(set.getRow());
      }
      return { ok: true, rows: rows };
    } finally {
      set.close();
    }
  }

  private static async batch(store: relationalStore.RdbStore, statements: Statement[]): Promise<DatabaseResult> {
    store.beginTransaction();
    try {
      for (const s of statements) {
        await store.execute(s.sql, s.args ?? []);
      }
      store.commit();
    } catch (e) {
      store.rollBack();
      throw new Error((e as BusinessError).message);
    }
    return { ok: true };
  }
}
