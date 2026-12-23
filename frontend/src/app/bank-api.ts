import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { firstValueFrom } from 'rxjs';
export interface Customer {id:number;name:string}
export interface Account {id:number;customerId:number;name:string;balance:number;currency:string}
export interface Movement {id:string;sourceId:number;targetId:number;amount:number;kind:string;reference:string;createdAt:string}
export interface Audit {id:number;operation:string;detail:string;createdAt:string}
@Injectable({providedIn:'root'})
export class BankApi {
 private http=inject(HttpClient);
 get<T>(path:string){return firstValueFrom(this.http.get<T>('/api/'+path));}
 post<T>(path:string,data:unknown){return firstValueFrom(this.http.post<T>('/api/'+path,data));}
}
