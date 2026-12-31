import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { Allocation, SplitApi } from './split-api';

describe('SplitApi', () => {
  let api: SplitApi;
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    api = TestBed.inject(SplitApi);
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('sends versioned percentage rules and keeps the authoritative personal share', async () => {
    const allocation: Allocation = {
      strategy: 'PERCENTAGE', personal_value: '66.67', members: [{ friend_id: 'friend', value: '33.33' }],
    };
    const result = firstValueFrom(api.edit('split', 3, allocation));
    const request = http.expectOne('/api/v1/splits/split');
    expect(request.request.method).toBe('PATCH');
    expect(request.request.body).toEqual({ version: 3, allocation });
    request.flush({ personal_amount: '6.67' });
    expect((await result).personal_amount).toBe('6.67');
  });

  it('sends exact receipt amounts and forwards the caller’s retry key', async () => {
    const result = firstValueFrom(api.receive('bill', 'friend', 'bank', '0.01', 'retry-key'));
    const request = http.expectOne('/api/v1/settlements');
    expect(request.request.headers.get('Idempotency-Key')).toBe('retry-key');
    expect(request.request.body).toEqual({ split_id: 'bill', friend_id: 'friend', account_id: 'bank', amount: '0.01' });
    request.flush({ id: 'receipt' });
    expect((await result).id).toBe('receipt');
  });

  it('creates groups, manages members, and sends explicit group_id only when provided', async () => {
    const created = firstValueFrom(api.addGroup({ name: 'Goa Trip', description: 'Weekend', member_ids: ['f1'] }));
    const createReq = http.expectOne('/api/v1/split-groups');
    expect(createReq.request.method).toBe('POST');
    expect(createReq.request.body).toEqual({ name: 'Goa Trip', description: 'Weekend', member_ids: ['f1'] });
    createReq.flush({ id: 'g1', name: 'Goa Trip', status: 'empty' });
    expect((await created).status).toBe('empty');

    const added = firstValueFrom(api.addGroupMember('g1', 'f2'));
    const addReq = http.expectOne('/api/v1/split-groups/g1/members');
    expect(addReq.request.method).toBe('POST');
    expect(addReq.request.body).toEqual({ friend_id: 'f2' });
    addReq.flush({ id: 'g1', member_ids: ['f1', 'f2'] });
    expect((await added).member_ids).toEqual(['f1', 'f2']);

    const ungrouped = firstValueFrom(api.edit('split-1', 2, {
      strategy: 'EQUAL', members: [{ friend_id: 'f1' }],
    }, null));
    const editReq = http.expectOne('/api/v1/splits/split-1');
    expect(editReq.request.body).toEqual({
      version: 2,
      allocation: { strategy: 'EQUAL', members: [{ friend_id: 'f1' }] },
      group_id: null,
    });
    editReq.flush({ id: 'split-1', group_id: null });
    expect((await ungrouped).group_id).toBeNull();
  });

  it('sends guarded delete requests for friends and split groups', async () => {
    const friendDel = firstValueFrom(api.deleteFriend('f-unused'));
    const fReq = http.expectOne('/api/v1/friends/f-unused');
    expect(fReq.request.method).toBe('DELETE');
    fReq.flush(null, { status: 204, statusText: 'No Content' });
    await friendDel;

    const groupDel = firstValueFrom(api.deleteGroup('g-empty'));
    const gReq = http.expectOne('/api/v1/split-groups/g-empty');
    expect(gReq.request.method).toBe('DELETE');
    gReq.flush(null, { status: 204, statusText: 'No Content' });
    await groupDel;
  });
});
