import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { CurrencyPipe, DatePipe, JsonPipe } from '@angular/common';
import { BankApi, Customer, Account, Movement, Audit } from './bank-api';

@Component({selector:'app-root',imports:[FormsModule,CurrencyPipe,DatePipe,JsonPipe],templateUrl:'./app.component.html'})
export class AppComponent implements OnInit {
 private api=inject(BankApi);
 customers=signal<Customer[]>([]); accounts=signal<Account[]>([]); history=signal<Movement[]>([]); audit=signal<Audit[]>([]);
 busy=signal(false); message=signal(''); error=signal(false); result=signal<unknown>(null);
 customerName=''; accountName=''; childName=''; customerId=1;
 kind='transfers'; sourceId=101; targetId=102; amount=100; reference='Demo transfer'; fail=false;
 requestId=crypto.randomUUID(); propagation='REQUIRED'; isolation='READ_COMMITTED'; concurrentAmount=700;
 ngOnInit(){void this.execute('Balances loaded',async()=>{});}
 owner(id:number){return this.customers().find(c=>c.id===id)?.name??'Unknown';}
 accountLabel(id:number){return this.accounts().find(a=>a.id===id)?.name??String(id);}
 total(){return this.accounts().reduce((sum,a)=>sum+a.balance,0);}
 async refresh(){
   const [c,a,h,u]=await Promise.all([this.api.get<Customer[]>('customers'),this.api.get<Account[]>('accounts'),this.api.get<Movement[]>('history'),this.api.get<Audit[]>('audit')]);
   this.customers.set(c);this.accounts.set(a);this.history.set(h);this.audit.set(u);
 }
 async execute(label:string,action:()=>Promise<unknown>){
   if(this.busy())return;
   this.busy.set(true);this.error.set(false);this.message.set('Working…');this.result.set(null);
   try {const response=await action();if(response!==undefined)this.result.set(response);this.message.set(label);}
   catch(e:any){this.error.set(true);this.message.set(e?.error?.message??e?.message??'Request failed');}
   try{await this.refresh();}catch(e){this.error.set(true);this.message.set(this.message()+' • Could not refresh data. Check backend connection.');}
   finally{this.busy.set(false);}
 }
 createCustomer(){return this.execute('Customer and zero-balance account committed',()=>this.api.post('customers',{name:this.customerName,accountName:this.accountName}));}
 createAccount(){return this.execute('Child account committed',()=>this.api.post('accounts',{customerId:this.customerId,name:this.childName}));}
 newId(){this.requestId=crypto.randomUUID();}
 setKind(){this.targetId=this.kind==='payments'?103:102;this.reference=this.kind==='payments'?'Utility bill':'Demo transfer';this.newId();}
 move(){return this.execute('Movement committed (or idempotent replay)',()=>this.api.post(this.kind,{sourceId:this.sourceId,targetId:this.targetId,amount:this.amount,reference:this.reference,requestId:this.requestId,failAfterDebit:this.fail}));}
 runPropagation(){return this.execute('Propagation experiment complete',()=>this.api.post('lab/propagation/'+this.propagation,{}));}
 runIsolation(){return this.execute('Isolation experiment complete',()=>this.api.post('lab/isolation/'+this.isolation,{}));}
 runConcurrent(){return this.execute('Two simultaneous transfer attempts completed',()=>this.api.post('lab/concurrent',{sourceId:this.sourceId,targetId:this.targetId,amount:this.concurrentAmount}));}
}
